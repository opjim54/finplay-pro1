package com.example.ui.update

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalMidnightRoyalColors
import com.example.update.AppUpdateDownloadService
import com.example.update.AppUpdateState
import com.example.update.AppUpdateUiState

/**
 * Premium Midnight Royal / Royal Cloud In-App Update Modal & Mandatory Lock Overlay.
 *
 * - Enforces non-dismissible full-app lock when `forceUpdate == true` (blocks back press,
 *   blocks outside touch, hides all Later/Cancel/Close affordances).
 * - Displays real-time download progress (percentage, downloaded MB / total MB, speed)
 *   and automatically launches the Android package installer upon completion.
 */
@Composable
fun AppUpdateOverlay(
    uiState: AppUpdateUiState,
    onStartOrResumeDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onDismissOptional: () -> Unit,
    onTriggerInstall: (auto: Boolean) -> Unit,
    onOpenInstallPermissionSettings: () -> Unit
) {
    if (!uiState.isOverlayVisible) return

    val royal = LocalMidnightRoyalColors.current
    val remote = uiState.remoteVersion
    val latestVersionLabel = remote?.latestVersion ?: uiState.progress.targetVersion.ifBlank { "Latest" }
    val installedVersionLabel = uiState.installedVersion.versionName
    val isMandatory = uiState.isForceUpdate

    // Block hardware/gesture Back press whenever mandatory update lock is active
    BackHandler(enabled = uiState.isMandatoryLockActive) {
        // Intentionally consumed: mandatory update cannot be bypassed with Back button
    }

    // Automatically open Android Package Installer once when download finishes in foreground
    LaunchedEffect(uiState.state, latestVersionLabel) {
        if (uiState.state == AppUpdateState.DOWNLOAD_COMPLETED &&
            uiState.autoInstallTriggeredForVersion != latestVersionLabel
        ) {
            onTriggerInstall(true)
        }
    }

    val scrimColor = if (isMandatory) {
        Color(0xE6050814)
    } else {
        Color(0xB8050814)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (!isMandatory && uiState.state == AppUpdateState.UPDATE_AVAILABLE) {
                        onDismissOptional()
                    }
                }
            )
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 24.dp)
            .testTag("app_update_overlay_root"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 20.dp,
            border = BorderStroke(
                width = 1.2.dp,
                color = if (isMandatory) royal.gold.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Premium Gradient Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF101935),
                                    Color(0xFF1D2D5E),
                                    Color(0xFF283A7A)
                                )
                            )
                        )
                        .padding(horizontal = 22.dp, vertical = 22.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Badge
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isMandatory) Color(0x33F59E0B) else Color(0x3338BDF8),
                            border = BorderStroke(
                                1.dp,
                                if (isMandatory) Color(0xFFF59E0B) else Color(0xFF38BDF8)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isMandatory) Icons.Default.Security else Icons.Default.NewReleases,
                                    contentDescription = null,
                                    tint = if (isMandatory) Color(0xFFFCD34D) else Color(0xFF7DD3FC),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (isMandatory) "REQUIRED UPDATE" else "OPTIONAL UPDATE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isMandatory) Color(0xFFFDE68A) else Color(0xFFBAE6FD),
                                    letterSpacing = 0.8.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Central Emblem
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFF3B82F6),
                                            Color(0xFF1D4ED8)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            val headerIcon = when (uiState.state) {
                                AppUpdateState.DOWNLOAD_COMPLETED,
                                AppUpdateState.INSTALL_PENDING -> Icons.Default.InstallMobile
                                AppUpdateState.DOWNLOADING -> Icons.Default.CloudDownload
                                AppUpdateState.DOWNLOAD_FAILED -> Icons.Default.ErrorOutline
                                AppUpdateState.INSTALL_PERMISSION_REQUIRED -> Icons.Default.Settings
                                else -> Icons.Default.SystemUpdate
                            }
                            Icon(
                                imageVector = headerIcon,
                                contentDescription = "App Update",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Text(
                            text = "New Update Available",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("update_popup_title")
                        )

                        Spacer(Modifier.height(10.dp))

                        // Version Transition Pill: Current -> Latest
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0x26FFFFFF)
                            ) {
                                Text(
                                    text = "Installed v$installedVersionLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFCBD5E1),
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = Color(0xFFFCD34D),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF22C55E)
                            ) {
                                Text(
                                    text = "Latest v$latestVersionLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF052E16),
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                        .testTag("update_latest_version_badge")
                                )
                            }
                        }
                    }
                }

                // Body Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (isMandatory) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        ) {
                            Text(
                                text = "This update is mandatory to keep FinPlay Pro secure and fully compatible. Please update now to continue.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Server Changelog ("What's New")
                    val notes = remote?.changelog.orEmpty()
                    if (notes.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "What's New",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 150.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    notes.forEach { item ->
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "•",
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = item,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Active Download / Progress / Error / Permission Panel
                    when (uiState.state) {
                        AppUpdateState.DOWNLOADING,
                        AppUpdateState.DOWNLOAD_PAUSED -> {
                            DownloadProgressPanel(uiState = uiState)
                        }
                        AppUpdateState.DOWNLOAD_COMPLETED,
                        AppUpdateState.INSTALL_PENDING -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0x1A22C55E),
                                border = BorderStroke(1.dp, Color(0x6622C55E))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = Color(0xFF16A34A),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Download Complete & Verified",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Tap Install Update below to launch the Android installer.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        AppUpdateState.INSTALL_PERMISSION_REQUIRED -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Install Permission Required",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = "Android requires permission to install updates from FinPlay Pro. Tap below, toggle 'Allow from this source', and return — installation will resume automatically.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                        AppUpdateState.DOWNLOAD_FAILED -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        text = uiState.errorMessage ?: "Download failed due to a connection error. Please retry.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        else -> Unit
                    }

                    // Inline status/error message for non-DOWNLOAD_FAILED states
                    if (!uiState.errorMessage.isNullOrBlank() &&
                        uiState.state != AppUpdateState.DOWNLOAD_FAILED &&
                        uiState.state != AppUpdateState.INSTALL_PERMISSION_REQUIRED
                    ) {
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // Action Buttons (Strict enforcement: NO Later/Cancel/Close when forceUpdate == true)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (uiState.state) {
                            AppUpdateState.MANDATORY_UPDATE_REQUIRED,
                            AppUpdateState.UPDATE_AVAILABLE -> {
                                Button(
                                    onClick = onStartOrResumeDownload,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("update_now_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Update Now", fontWeight = FontWeight.Bold)
                                }

                                if (!isMandatory) {
                                    TextButton(
                                        onClick = onDismissOptional,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("update_later_button")
                                    ) {
                                        Text("Later", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            AppUpdateState.DOWNLOADING -> {
                                OutlinedButton(
                                    onClick = onPauseDownload,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("update_pause_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Pause Download", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            AppUpdateState.DOWNLOAD_PAUSED -> {
                                Button(
                                    onClick = onStartOrResumeDownload,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("update_resume_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Resume Download", fontWeight = FontWeight.Bold)
                                }
                            }
                            AppUpdateState.DOWNLOAD_FAILED -> {
                                Button(
                                    onClick = onRetryDownload,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("update_retry_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Retry Download", fontWeight = FontWeight.Bold)
                                }
                                if (!isMandatory) {
                                    TextButton(
                                        onClick = onDismissOptional,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("update_later_button")
                                    ) {
                                        Text("Later")
                                    }
                                }
                            }
                            AppUpdateState.DOWNLOAD_COMPLETED,
                            AppUpdateState.INSTALL_PENDING -> {
                                Button(
                                    onClick = { onTriggerInstall(false) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("update_install_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF16A34A),
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Install Update", fontWeight = FontWeight.Bold)
                                }
                            }
                            AppUpdateState.INSTALL_PERMISSION_REQUIRED -> {
                                Button(
                                    onClick = onOpenInstallPermissionSettings,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("update_permission_settings_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Open Install Settings", fontWeight = FontWeight.Bold)
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadProgressPanel(uiState: AppUpdateUiState) {
    val p = uiState.progress
    val isPaused = uiState.state == AppUpdateState.DOWNLOAD_PAUSED
    val animatedFraction by animateFloatAsState(
        targetValue = (p.progressPercent.coerceIn(0, 100)) / 100f,
        animationSpec = tween(durationMillis = 280),
        label = "update_progress_anim"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPaused) "Download Paused" else "Downloading Update...",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (p.isIndeterminate) {
                        AppUpdateDownloadService.formatBytes(p.downloadedBytes)
                    } else {
                        "${p.progressPercent}%"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("update_progress_percent")
                )
            }

            if (p.isIndeterminate && !isPaused) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            } else {
                LinearProgressIndicator(
                    progress = { animatedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val sizeLabel = if (p.totalBytes > 0L) {
                    "${AppUpdateDownloadService.formatBytes(p.downloadedBytes)} / ${AppUpdateDownloadService.formatBytes(p.totalBytes)}"
                } else {
                    "${AppUpdateDownloadService.formatBytes(p.downloadedBytes)} downloaded"
                }
                Text(
                    text = sizeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val speedLabel = if (!isPaused && p.speedBytesPerSec > 0L) {
                    AppUpdateDownloadService.formatSpeed(p.speedBytesPerSec)
                } else if (isPaused) {
                    "Paused"
                } else {
                    "Connecting..."
                }
                Text(
                    text = speedLabel,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
