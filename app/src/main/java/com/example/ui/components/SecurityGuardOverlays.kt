package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.security.SecurityAuditReport

/**
 * Runtime integrity warning dialog shown when root access, Magisk/KernelSU/BusyBox,
 * hooking frameworks (Frida/Xposed/Substrate), or APK tampering is detected.
 * Clearly informs the user that critical wallet operations and game/tournament access are restricted.
 */
@Composable
fun RuntimeIntegrityWarningDialog(
    report: SecurityAuditReport,
    onAcknowledge: () -> Unit,
    onRecheck: (() -> Unit)? = null
) {
    val reasons = report.detectedRiskReasons
    val warningColor = MaterialTheme.colorScheme.error
    AlertDialog(
        onDismissRequest = onAcknowledge,
        icon = {
            Icon(
                imageVector = Icons.Default.GppMaybe,
                contentDescription = "Security Restriction Warning",
                tint = warningColor,
                modifier = Modifier.size(34.dp)
            )
        },
        title = {
            Text(
                text = "Security Protection Active",
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "FynPlay Pro detected root access or app tampering on this device. To protect your funds and maintain fair play, critical wallet transactions and game access are currently restricted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = warningColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, warningColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        reasons.forEach { reason ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = warningColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = null,
                            tint = warningColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Restricted: Deposits, Withdrawals, Wallet Transfers, Arena Games & Tournaments. Use an official, unrooted device to unlock full access.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = "Integrity Score: ${report.integrityScore}/100 (${report.statusLabel})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = if (onRecheck != null) {
            {
                TextButton(
                    onClick = onRecheck,
                    modifier = Modifier.testTag("integrity_warning_recheck_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Re-check")
                }
            }
        } else null,
        confirmButton = {
            Button(
                onClick = onAcknowledge,
                colors = ButtonDefaults.buttonColors(containerColor = warningColor),
                modifier = Modifier.testTag("integrity_warning_acknowledge_button")
            ) {
                Text("I Understand", fontWeight = FontWeight.Bold)
            }
        }
    )
}

/**
 * Persistent high-visibility banner displayed in Wallet and Arena screens whenever
 * critical operations are locked due to root or runtime tampering detection.
 */
@Composable
fun DeviceRestrictedBanner(
    report: SecurityAuditReport,
    onShowDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!report.restrictCriticalOperations) return
    val errorColor = MaterialTheme.colorScheme.error
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = errorColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, errorColor.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("security_restricted_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.GppMaybe,
                contentDescription = "Device Security Restriction Active",
                tint = errorColor,
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Wallet & Game Access Restricted",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = errorColor
                )
                Text(
                    text = report.restrictionSummary.ifBlank {
                        "Root or app tampering detected on this device."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onShowDetails,
                modifier = Modifier.testTag("security_restricted_details_button")
            ) {
                Text(
                    text = "Details",
                    fontWeight = FontWeight.Bold,
                    color = errorColor
                )
            }
        }
    }
}

/**
 * Full-screen Admin Biometric Lock gate shown when Admin Biometric Lock is enabled
 * upon entering or returning to the Admin Portal.
 */
@Composable
fun AdminBiometricLockOverlay(
    biometricAvailable: Boolean,
    errorMessage: String?,
    onUnlockWithBiometric: () -> Unit,
    onExitAdmin: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Admin Portal Locked",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                Text(
                    text = "Admin Portal Protected",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (biometricAvailable) {
                        "Verify with your device fingerprint or face unlock to access Admin controls."
                    } else {
                        "Biometric hardware is unavailable on this device. You can unlock or sign out."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (!errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Button(
                    onClick = onUnlockWithBiometric,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("admin_biometric_unlock_button")
                ) {
                    Icon(
                        imageVector = if (biometricAvailable) Icons.Default.Fingerprint else Icons.Default.Security,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (biometricAvailable) "Unlock Admin Portal" else "Continue to Admin",
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = onExitAdmin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("admin_biometric_exit_button")
                ) {
                    Text("Sign Out of Admin")
                }
            }
        }
    }
}
