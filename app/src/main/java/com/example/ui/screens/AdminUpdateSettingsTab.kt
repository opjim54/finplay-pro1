package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.DateTimeUtil
import com.example.ui.components.LedgerCard
import com.example.update.AppUpdateDefaults
import com.example.update.GlobalUpdateConfig
import com.example.update.InstalledAppVersion
import com.example.update.UpdateConfigHistoryEntry
import com.example.update.UpdateConfigSource
import com.example.update.UpdateUrlValidator
import com.example.update.VersionUrlDiagnosticResult

/**
 * Admin Panel -> Global Update Settings Tab.
 *
 * Allows authenticated Administrators to centrally manage:
 * - APK Download URL (default: https://jtblion.top/app/app.apk)
 * - Version Check URL (default: https://jtblion.top/app/version.json)
 *
 * Changes save directly to Firestore (`app_config/update_settings`) with an immutable audit
 * history (`history/{entryId}`), propagating immediately to every FynPlay Pro device on launch.
 */
@Composable
fun AdminUpdateSettingsTab(
    globalConfig: GlobalUpdateConfig,
    installedVersion: InstalledAppVersion,
    configHistory: List<UpdateConfigHistoryEntry>,
    adminAuthEmail: String?,
    isBusy: Boolean,
    diagnosticResult: VersionUrlDiagnosticResult?,
    onSignInAdminGoogle: () -> Unit,
    onSaveGlobalUrls: (apkUrl: String, versionUrl: String) -> Unit,
    onRefreshFromCloud: () -> Unit,
    onTestVersionUrl: (versionUrl: String, apkUrl: String) -> Unit
) {
    var apkUrlInput by remember(globalConfig.apkDownloadUrl, globalConfig.configVersion) {
        mutableStateOf(globalConfig.apkDownloadUrl.ifBlank { AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL })
    }
    var versionUrlInput by remember(globalConfig.versionCheckUrl, globalConfig.configVersion) {
        mutableStateOf(globalConfig.versionCheckUrl.ifBlank { AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL })
    }

    val apkValidation = remember(apkUrlInput) {
        UpdateUrlValidator.validateHttpsUrl(apkUrlInput, "APK Download URL")
    }
    val versionValidation = remember(versionUrlInput) {
        UpdateUrlValidator.validateHttpsUrl(versionUrlInput, "Version Check URL")
    }
    val canSave = apkValidation.isValid && versionValidation.isValid && !isBusy

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Status Banner
        item(key = "update_settings_status") {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column {
                            Text(
                                text = "Global In-App Update Settings",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Installed App: v${installedVersion.versionName} (Code ${installedVersion.versionCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefreshFromCloud,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("admin_update_refresh_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Cloud Config")
                    }
                }

                Spacer(Modifier.height(10.dp))

                val sourceBadgeText = when (globalConfig.source) {
                    UpdateConfigSource.CLOUD_LIVE -> "Cloud Synced Live (Rev #${globalConfig.configVersion.coerceAtLeast(1)})"
                    UpdateConfigSource.LOCAL_CACHE_FALLBACK -> "Offline Cache Fallback"
                    UpdateConfigSource.DEFAULT_FALLBACK -> "Using Default Global URLs"
                }
                val sourceColor = when (globalConfig.source) {
                    UpdateConfigSource.CLOUD_LIVE -> Color(0xFF16A34A)
                    UpdateConfigSource.LOCAL_CACHE_FALLBACK -> Color(0xFFD97706)
                    UpdateConfigSource.DEFAULT_FALLBACK -> MaterialTheme.colorScheme.primary
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = sourceColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, sourceColor.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (globalConfig.source == UpdateConfigSource.CLOUD_LIVE) {
                                Icons.Default.CloudDone
                            } else {
                                Icons.Default.CloudSync
                            },
                            contentDescription = null,
                            tint = sourceColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sourceBadgeText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = sourceColor
                            )
                            if (globalConfig.updatedByEmail.isNotBlank() && globalConfig.updatedAtMillis > 0L) {
                                Text(
                                    text = "Last updated by ${globalConfig.updatedByEmail} • ${DateTimeUtil.formatDateTime(globalConfig.updatedAtMillis)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Admin Google Firebase Auth status check
                Spacer(Modifier.height(10.dp))
                if (adminAuthEmail.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Admin Cloud Authorization Required",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Text(
                                text = "Sign in with your authorized Admin Google account so your URL updates publish globally to every FynPlay Pro user.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Button(
                                onClick = onSignInAdminGoogle,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_update_google_signin_button")
                            ) {
                                Text("Sign in with Google (Admin)")
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Authenticated Admin: $adminAuthEmail",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF16A34A)
                    )
                }
            }
        }

        // 2. Editable Global URL Configuration Form
        item(key = "update_settings_form") {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Global Update Endpoints",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "All user devices automatically fetch these URLs on app launch without requiring a new app build.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(12.dp))

                // Field 1: APK Download URL
                OutlinedTextField(
                    value = apkUrlInput,
                    onValueChange = { apkUrlInput = it },
                    label = { Text("APK Download URL") },
                    placeholder = { Text(AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL) },
                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { apkUrlInput = AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL },
                            modifier = Modifier.testTag("reset_apk_url_button")
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = "Reset APK URL to default")
                        }
                    },
                    isError = !apkValidation.isValid,
                    supportingText = {
                        if (!apkValidation.isValid) {
                            Text(apkValidation.errorMessage ?: "Invalid HTTPS URL", color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Takes highest priority for all APK downloads across devices.")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_apk_download_url_input")
                )

                Spacer(Modifier.height(10.dp))

                // Field 2: Version Check URL
                OutlinedTextField(
                    value = versionUrlInput,
                    onValueChange = { versionUrlInput = it },
                    label = { Text("Version Check URL") },
                    placeholder = { Text(AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL) },
                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { versionUrlInput = AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL },
                            modifier = Modifier.testTag("reset_version_url_button")
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = "Reset Version URL to default")
                        }
                    },
                    isError = !versionValidation.isValid,
                    supportingText = {
                        if (!versionValidation.isValid) {
                            Text(versionValidation.errorMessage ?: "Invalid HTTPS URL", color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Authoritative JSON endpoint checked by every user at app launch.")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_version_check_url_input")
                )

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onSaveGlobalUrls(apkUrlInput.trim(), versionUrlInput.trim()) },
                        enabled = canSave,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("admin_save_update_urls_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Saving...")
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save Global URLs", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = { onTestVersionUrl(versionUrlInput.trim(), apkUrlInput.trim()) },
                        enabled = versionValidation.isValid && !isBusy,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("admin_test_version_url_button")
                    ) {
                        Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test JSON")
                    }
                }

                // Live Test Diagnostic Result
                diagnosticResult?.let { diag ->
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (diag.success) Color(0x1A22C55E) else MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(
                            1.dp,
                            if (diag.success) Color(0x6622C55E) else MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (diag.success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (diag.success) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = diag.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (diag.success) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // 3. URL Priority Reference Card
        item(key = "update_url_priority_card") {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Active Global URL Priority Policy",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "1. Version Check: Global Admin Panel Version Check URL (authoritative)\n" +
                        "2. APK Download Priority 1: Global Admin Panel APK Download URL\n" +
                        "3. APK Download Priority 2: downloadUrl from version.json\n" +
                        "4. Fallback: ${AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 4. Configuration Change History
        item(key = "update_history_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Configuration Change History (${configHistory.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (configHistory.isEmpty()) {
            item(key = "update_history_empty") {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No cloud URL changes logged yet. Saving above records an immutable audit entry with your admin email and timestamp.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(configHistory, key = { it.id }) { entry ->
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entry.adminEmail.ifBlank { "Admin" },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (entry.changedAtMillis > 0L) {
                            Text(
                                text = DateTimeUtil.formatDateTime(entry.changedAtMillis),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "APK URL: ${entry.apkDownloadUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Version URL: ${entry.versionCheckUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
