package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.DateTimeUtil
import com.example.domain.voice.VoiceAlertLevel
import com.example.domain.voice.VoiceMonthlyUsageRecord
import com.example.domain.voice.VoiceProviderConfig
import com.example.domain.voice.VoiceProviderQuotaManager
import com.example.domain.voice.VoiceProviderStatus
import com.example.ui.components.LedgerCard

@Composable
fun AdminVoiceProvidersTab(
    providers: List<VoiceProviderConfig>,
    monthlyHistory: List<VoiceMonthlyUsageRecord>,
    onAddOrUpdateProvider: (
        accountName: String,
        appId: String,
        secretKeyName: String,
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double,
        priority: Int,
        status: VoiceProviderStatus,
        existingProviderId: String?
    ) -> Unit,
    onUpdateStatus: (providerId: String, status: VoiceProviderStatus) -> Unit,
    onReconcileUsage: (
        providerId: String,
        verifiedMinutes: Double,
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double
    ) -> Unit,
    onDeleteProvider: (providerId: String) -> Unit,
    onSyncCloudNow: () -> Unit,
    onCopiedNotice: (String) -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var reconcileTarget by remember { mutableStateOf<VoiceProviderConfig?>(null) }

    val activeForNewMatches = remember(providers) {
        VoiceProviderQuotaManager.selectCurrentProviderForNewMatches(providers)
    }
    val totalActiveSessions = remember(providers) { providers.sumOf { it.activeSessions } }
    val totalRemainingMinutes = remember(providers) {
        providers
            .filter { it.status != VoiceProviderStatus.DISABLED }
            .sumOf { it.remainingMinutes }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_voice_providers_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live New-Match Routing & Summary Card
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.GraphicEq,
                                contentDescription = "WarLand Voice Provider Manager",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "WarLand Agora Voice Manager",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Multi-Account Quota & Strict Match Session Lock",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onSyncCloudNow,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("voice_sync_cloud_btn")
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = "Sync Cloud", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    val routingBg = if (activeForNewMatches != null) Color(0xFF065F46).copy(alpha = 0.16f)
                    else Color(0xFFDC2626).copy(alpha = 0.16f)
                    val routingAccent = if (activeForNewMatches != null) Color(0xFF10B981) else Color(0xFFEF4444)

                    Surface(
                        color = routingBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, routingAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (activeForNewMatches != null) {
                                    "CURRENT PROVIDER FOR NEW MATCHES: ${activeForNewMatches.accountName}"
                                } else {
                                    "ALL VOICE QUOTAS EXHAUSTED — VOICE PAUSED FOR NEW MATCHES"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = routingAccent
                            )
                            Text(
                                text = if (activeForNewMatches != null) {
                                    "App ID: ${activeForNewMatches.appId.take(10)}…${activeForNewMatches.appId.takeLast(6)} • Remaining: ${VoiceProviderQuotaManager.formatMinutes(activeForNewMatches.remainingMinutes)} • Active Sessions: $totalActiveSessions"
                                } else {
                                    "Add or enable an authorized Agora account, or wait for UTC monthly rollover (${VoiceProviderQuotaManager.currentUtcPeriodKey()}). Gameplay is unaffected."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VoiceKpiPill(
                            label = "Pool Remaining",
                            value = VoiceProviderQuotaManager.formatMinutes(totalRemainingMinutes),
                            modifier = Modifier.weight(1f)
                        )
                        VoiceKpiPill(
                            label = "Active Sessions",
                            value = totalActiveSessions.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        VoiceKpiPill(
                            label = "UTC Period",
                            value = VoiceProviderQuotaManager.currentUtcPeriodKey(),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showAddDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voice_add_provider_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Agora Account", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 2. Zero-Secret Security Guarantee Notice
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Default.Security,
                        contentDescription = "Secret Manager Security",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Zero Hardcoded Certificates Policy",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "App Certificates are NEVER stored in the app or Firestore. Each account references a Firebase Secret Manager key name (e.g. AGORA_CERT_ACCOUNT_A) used solely by Cloud Functions to mint short-lived RTC tokens.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 3. Configured Agora Provider Cards
        items(providers, key = { it.providerId }) { provider ->
            VoiceProviderCard(
                provider = provider,
                isCurrentRoutingTarget = activeForNewMatches?.providerId == provider.providerId,
                canDelete = provider.providerId != "agora_account_a" && provider.providerId != "agora_account_b",
                onStatusChange = { newStatus -> onUpdateStatus(provider.providerId, newStatus) },
                onReconcileClick = { reconcileTarget = provider },
                onCopySecretCommand = {
                    val cmd = "firebase functions:secrets:set ${provider.secretKeyName}"
                    copyToClipboard(context, "Firebase Secret CLI", cmd)
                    onCopiedNotice("Copied CLI command: $cmd")
                },
                onDeleteClick = { onDeleteProvider(provider.providerId) }
            )
        }

        // 4. Monthly Historical Usage Ledger
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = "Monthly Voice Usage History",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Monthly Usage History",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (monthlyHistory.isEmpty()) {
                        Text(
                            text = "Monthly participant-minute snapshots appear here as matches run or after you reconcile Agora Console billing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        monthlyHistory.take(12).forEach { rec ->
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rec.periodKey} • ${rec.accountName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Limit: ${VoiceProviderQuotaManager.formatMinutes(rec.effectiveLimitMinutes)} • Reconciled: ${VoiceProviderQuotaManager.formatMinutes(rec.reconciledMinutes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = VoiceProviderQuotaManager.formatMinutes(rec.participantMinutes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddVoiceProviderDialog(
            suggestedPriority = (providers.maxOfOrNull { it.priority } ?: 0) + 1,
            suggestedSecretKey = "AGORA_CERT_ACCOUNT_${('A' + providers.size).coerceAtMost('Z')}",
            onDismiss = { showAddDialog = false },
            onSave = { name, appId, secretKey, threshold, margin, priority, status ->
                onAddOrUpdateProvider(name, appId, secretKey, threshold, margin, priority, status, null)
                showAddDialog = false
            }
        )
    }

    reconcileTarget?.let { target ->
        ReconcileVoiceUsageDialog(
            provider = target,
            onDismiss = { reconcileTarget = null },
            onConfirm = { verifiedMins, threshold, margin ->
                onReconcileUsage(target.providerId, verifiedMins, threshold, margin)
                reconcileTarget = null
            }
        )
    }
}

@Composable
private fun VoiceKpiPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VoiceProviderCard(
    provider: VoiceProviderConfig,
    isCurrentRoutingTarget: Boolean,
    canDelete: Boolean,
    onStatusChange: (VoiceProviderStatus) -> Unit,
    onReconcileClick: () -> Unit,
    onCopySecretCommand: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val progressColor = when (provider.alertLevel) {
        VoiceAlertLevel.EXHAUSTED, VoiceAlertLevel.CRITICAL_98 -> Color(0xFFEF4444)
        VoiceAlertLevel.HIGH_90 -> Color(0xFFF97316)
        VoiceAlertLevel.WARNING_80 -> Color(0xFFEAB308)
        VoiceAlertLevel.NORMAL -> Color(0xFF10B981)
    }

    LedgerCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "#${provider.priority} ${provider.accountName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isCurrentRoutingTarget) {
                            Surface(
                                color = Color(0xFF10B981).copy(alpha = 0.2f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "ROUTING",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF10B981),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "App ID: ${provider.appId}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Secret Key: ${provider.secretKeyName}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (provider.alertLevel != VoiceAlertLevel.NORMAL) {
                    Surface(
                        color = progressColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = progressColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = provider.alertLevel.name,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = progressColor
                            )
                        }
                    }
                }
            }

            // Quota progress bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Used: ${VoiceProviderQuotaManager.formatMinutes(provider.monthlyParticipantMinutes)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Remaining: ${VoiceProviderQuotaManager.formatMinutes(provider.remainingMinutes)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = progressColor
                    )
                }
                LinearProgressIndicator(
                    progress = { provider.usageRatio },
                    color = progressColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
                Text(
                    text = "Threshold: ${provider.monthlyThresholdMinutes.toInt()}m • Margin: ${provider.safetyMarginPercent.toInt()}% (Cutoff: ${provider.effectiveLimitMinutes.toInt()}m) • Active Sessions: ${provider.activeSessions}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val lastRecText = provider.lastReconciledAtMillis?.let { ts ->
                    val sign = if (provider.reconciliationDeltaMinutes >= 0) "+" else ""
                    "Last reconciled: ${DateTimeUtil.formatDateTime(ts)} (${provider.lastReconciledMinutes.toInt()}m, Δ $sign${"%.1f".format(provider.reconciliationDeltaMinutes)}m)"
                } ?: "Last reconciled: Not yet reconciled with Agora Console"
                Text(
                    text = lastRecText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Status Selector Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VoiceProviderStatus.entries.forEach { st ->
                    FilterChip(
                        selected = provider.status == st,
                        onClick = { onStatusChange(st) },
                        label = { Text(st.name, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("voice_status_${provider.providerId}_${st.name}")
                    )
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onReconcileClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("voice_reconcile_${provider.providerId}")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reconcile", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onCopySecretCommand,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Secret CLI", style = MaterialTheme.typography.labelMedium)
                }
                if (canDelete) {
                    OutlinedButton(
                        onClick = onDeleteClick,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Remove Provider",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddVoiceProviderDialog(
    suggestedPriority: Int,
    suggestedSecretKey: String,
    onDismiss: () -> Unit,
    onSave: (
        accountName: String,
        appId: String,
        secretKeyName: String,
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double,
        priority: Int,
        status: VoiceProviderStatus
    ) -> Unit
) {
    var accountName by remember { mutableStateOf("Agora Account #$suggestedPriority") }
    var appId by remember { mutableStateOf("") }
    var secretKeyName by remember { mutableStateOf(suggestedSecretKey) }
    var thresholdText by remember { mutableStateOf("9990") }
    var marginText by remember { mutableStateOf("2") }
    var priorityText by remember { mutableStateOf(suggestedPriority.toString()) }
    var status by remember { mutableStateOf(VoiceProviderStatus.STANDBY) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Agora Voice Account", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Store only the App ID and Firebase Secret Manager key name here. Never enter an App Certificate into the app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = accountName,
                    onValueChange = { accountName = it },
                    label = { Text("Account Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = appId,
                    onValueChange = { appId = it.trim() },
                    label = { Text("Agora App ID (32 hex chars)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = secretKeyName,
                    onValueChange = { secretKeyName = it.uppercase().replace(" ", "_") },
                    label = { Text("Firebase Secret Key Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = thresholdText,
                        onValueChange = { thresholdText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Limit (min)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = marginText,
                        onValueChange = { marginText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Margin %") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = priorityText,
                        onValueChange = { priorityText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Priority") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(VoiceProviderStatus.ACTIVE, VoiceProviderStatus.STANDBY, VoiceProviderStatus.DISABLED).forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st.name, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                validationError?.let { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cleanAppId = appId.trim()
                val cleanKey = secretKeyName.trim().uppercase()
                when {
                    accountName.trim().length < 2 -> validationError = "Enter a descriptive account name."
                    !VoiceProviderQuotaManager.isValidAppId(cleanAppId) ->
                        validationError = "App ID must be exactly 32 hexadecimal characters."
                    !VoiceProviderQuotaManager.isValidSecretKeyName(cleanKey) ->
                        validationError = "Secret key must be UPPERCASE A-Z, 0-9, and underscores."
                    else -> {
                        val thr = thresholdText.toDoubleOrNull()?.coerceIn(100.0, 10_000_000.0) ?: 9990.0
                        val mrg = marginText.toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: 2.0
                        val pri = priorityText.toIntOrNull()?.coerceIn(1, 1000) ?: suggestedPriority
                        onSave(accountName.trim(), cleanAppId, cleanKey, thr, mrg, pri, status)
                    }
                }
            }) {
                Text("Save Account")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ReconcileVoiceUsageDialog(
    provider: VoiceProviderConfig,
    onDismiss: () -> Unit,
    onConfirm: (verifiedMinutes: Double, thresholdMinutes: Double, safetyMarginPercent: Double) -> Unit
) {
    var verifiedText by remember(provider.providerId) {
        mutableStateOf(provider.monthlyParticipantMinutes.toInt().toString())
    }
    var thresholdText by remember(provider.providerId) {
        mutableStateOf(provider.monthlyThresholdMinutes.toInt().toString())
    }
    var marginText by remember(provider.providerId) {
        mutableStateOf(provider.safetyMarginPercent.toInt().toString())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reconcile Agora Billing", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter the verified monthly participant-minutes shown in Agora Console for ${provider.accountName} to align local tracking and adjust safety margin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = verifiedText,
                    onValueChange = { verifiedText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Verified Agora Minutes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = thresholdText,
                        onValueChange = { thresholdText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Threshold (min)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = marginText,
                        onValueChange = { marginText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Safety Margin %") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val mins = verifiedText.toDoubleOrNull()?.coerceIn(0.0, 10_000_000.0) ?: provider.monthlyParticipantMinutes
                val thr = thresholdText.toDoubleOrNull()?.coerceIn(100.0, 10_000_000.0) ?: provider.monthlyThresholdMinutes
                val mrg = marginText.toDoubleOrNull()?.coerceIn(0.0, 50.0) ?: provider.safetyMarginPercent
                onConfirm(mins, thr, mrg)
            }) {
                Text("Apply Reconciliation")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
