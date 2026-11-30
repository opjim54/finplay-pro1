package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.i18n.LocalStrings

@Composable
fun LockScreen(
    biometricAvailable: Boolean,
    biometricEnabled: Boolean,
    expectedPinLength: Int = 4,
    authError: String?,
    onVerifyPin: (String) -> Boolean,
    onVerifyPinAsync: ((String, (Boolean) -> Unit) -> Unit)? = null,
    onClearError: () -> Unit = {},
    onRequestBiometric: () -> Unit,
    onLogout: () -> Unit
) {
    val strings = LocalStrings.current
    val targetPinLen = expectedPinLength.coerceIn(4, 6)
    var pin by remember { mutableStateOf("") }
    var verifying by remember { mutableStateOf(false) }

    val submitPin: (String) -> Unit = { candidate ->
        if (!verifying) {
            if (onVerifyPinAsync != null) {
                verifying = true
                onVerifyPinAsync(candidate) { matched ->
                    verifying = false
                    pin = ""
                    if (!matched) {
                        // authError state is updated by ViewModel
                    }
                }
            } else {
                if (onVerifyPin(candidate)) {
                    pin = ""
                }
            }
        }
    }

    LaunchedEffect(biometricAvailable, biometricEnabled) {
        if (biometricAvailable && biometricEnabled) {
            onRequestBiometric()
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = strings.lockScreenTitle,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = strings.lockScreenTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = strings.enterPinPrompt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // PIN Dots (dynamically matches user's configured PIN length)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(targetPinLen) { idx ->
                        val filled = idx < pin.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }

                if (!authError.isNullOrBlank()) {
                    Text(
                        text = authError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                // Numeric Keypad
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("CLR", "0", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            row.forEach { key ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    modifier = Modifier
                                        .size(72.dp, 56.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(enabled = !verifying) {
                                            when (key) {
                                                "CLR" -> {
                                                    pin = ""
                                                    onClearError()
                                                }
                                                "DEL" -> {
                                                    if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                                    onClearError()
                                                }
                                                else -> if (pin.length < targetPinLen) {
                                                    onClearError()
                                                    pin += key
                                                    if (pin.length == targetPinLen) {
                                                        submitPin(pin)
                                                    }
                                                }
                                            }
                                        }
                                        .testTag("pin_key_$key")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "DEL") {
                                            Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Delete")
                                        } else {
                                            Text(
                                                text = key,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (pin.length >= 4) {
                    Button(
                        onClick = { submitPin(pin) },
                        enabled = !verifying,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_unlock_submit_button")
                    ) {
                        Text(strings.signIn)
                    }
                }

                if (biometricAvailable && biometricEnabled) {
                    OutlinedButton(
                        onClick = onRequestBiometric,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.useBiometric)
                    }
                }

                TextButton(onClick = onLogout) {
                    Text(strings.logout)
                }
            }
        }
    }
}
