package com.example.ui.payment

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.WalletPaymentChannel
import com.example.domain.games.PlayPaymentConfig
import com.example.payment.piprapay.PipraPayDepositUiState
import com.example.payment.piprapay.PipraPayGlobalConfig
import com.example.payment.piprapay.PipraPayUiPhase
import com.example.ui.theme.LocalMidnightRoyalColors

private data class PipraMethodMeta(
    val channel: WalletPaymentChannel,
    val label: String,
    val shortBadge: String,
    val accent: Color
)

private val PIPRA_ALL_METHODS = listOf(
    PipraMethodMeta(WalletPaymentChannel.BKASH, "bKash", "bK", Color(0xFFE2136E)),
    PipraMethodMeta(WalletPaymentChannel.NAGAD, "Nagad", "NG", Color(0xFFF97316)),
    PipraMethodMeta(WalletPaymentChannel.ROCKET, "Rocket", "RK", Color(0xFF8B5CF6)),
    PipraMethodMeta(WalletPaymentChannel.BINANCE, "Binance", "BN", Color(0xFFEAB308))
)

/**
 * Midnight Royal / Royal Cloud Instant Auto-Deposit sheet powered by PipraPay.
 * Lets users choose their preferred payment method (bKash / Nagad / Rocket / Binance),
 * pick or enter the amount, and jump straight to the PipraPay checkout WebView.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PipraPayDepositSheet(
    paymentConfig: PlayPaymentConfig,
    pipraPayConfig: PipraPayGlobalConfig,
    pipraPayUiState: PipraPayDepositUiState,
    defaultName: String,
    defaultContact: String,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onStartAutoDeposit: (amount: Double, fullName: String, emailOrMobile: String, selectedMethod: String) -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    val quickAmounts = listOf(50, 100, 250, 500, 1000)

    val enabledMethods = remember(paymentConfig) {
        val active = PIPRA_ALL_METHODS.filter { paymentConfig.isDepositEnabled(it.channel) }
        active.ifEmpty { PIPRA_ALL_METHODS.take(3) }
    }
    var selectedMethod by remember(enabledMethods) { mutableStateOf(enabledMethods.first()) }
    var amountText by remember { mutableStateOf("100") }
    var fullName by remember(defaultName) { mutableStateOf(defaultName.ifBlank { "FynPlay Player" }) }
    var emailOrMobile by remember(defaultContact) { mutableStateOf(defaultContact) }

    val parsedAmount = com.example.domain.parseMoneyInput(amountText) ?: 0.0
    val minDeposit = paymentConfig.minDeposit.coerceAtLeast(1.0)
    val isAmountValid = parsedAmount >= minDeposit
    val isCreating = pipraPayUiState.phase == PipraPayUiPhase.CREATING_CHARGE

    ModalBottomSheet(onDismissRequest = { if (!isCreating) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Header Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0F172A), Color(0xFF1E3A5F), Color(0xFF0F4C5C))
                            )
                        )
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x3322C55E),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "অটো ডিপোজিট (PipraPay)" else "Instant Auto Deposit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = if (isBn) "মেথড ও অ্যামাউন্ট সিলেক্ট করে পেমেন্ট করলেই সাথে সাথে ব্যালেন্স যোগ হবে।"
                            else "Choose your method & amount — balance credits automatically after checkout.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
            }

            if (!pipraPayUiState.isApiKeyConfigured) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "PIPRAPAY_API_KEY is not configured yet in AI Studio Secrets. Add your PipraPay API key in the Secrets panel to activate live automatic deposits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            // Step 1: Payment Method Selector (bKash / Nagad / Rocket / Binance)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isBn) "১. পেমেন্ট মেথড সিলেক্ট করুন" else "1. Select Payment Method",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    enabledMethods.forEach { method ->
                        val isSelected = selectedMethod.channel == method.channel
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) method.accent.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                width = if (isSelected) 1.8.dp else 1.dp,
                                color = if (isSelected) method.accent else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isCreating) { selectedMethod = method }
                                .testTag("piprapay_method_${method.channel.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                            ) {
                                Column(
                                    modifier = Modifier.align(Alignment.Center),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(method.accent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = method.shortBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White
                                        )
                                    }
                                    Text(
                                        text = method.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        color = if (isSelected) method.accent else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = method.accent,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Step 2: Quick Amount Pills
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isBn) "২. অ্যামাউন্ট বেছে নিন (${pipraPayConfig.currency})"
                    else "2. Select Amount (${pipraPayConfig.currency})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickAmounts.forEach { preset ->
                        val selected = amountText == preset.toString()
                        FilterChip(
                            selected = selected,
                            onClick = { amountText = preset.toString() },
                            label = { Text("৳$preset", fontWeight = FontWeight.Bold) },
                            modifier = Modifier.testTag("piprapay_quick_amount_$preset")
                        )
                    }
                }
            }

            // Custom Amount Field
            OutlinedTextField(
                value = amountText,
                onValueChange = { input -> amountText = input.filter { it.isDigit() || it == '.' } },
                label = {
                    Text(
                        if (isBn) "ডিপোজিট অ্যামাউন্ট (সর্বনিম্ন ৳${minDeposit.toInt()})"
                        else "Deposit Amount (Min ৳${minDeposit.toInt()})"
                    )
                },
                leadingIcon = { Icon(Icons.Default.Payments, contentDescription = null) },
                prefix = { Text("৳ ") },
                isError = amountText.isNotBlank() && !isAmountValid,
                supportingText = {
                    if (amountText.isNotBlank() && !isAmountValid) {
                        Text("Minimum deposit is ৳${minDeposit.toInt()}", color = MaterialTheme.colorScheme.error)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("piprapay_amount_input")
            )

            // Payer Name & Contact
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it },
                label = { Text(if (isBn) "আপনার নাম" else "Full Name") },
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("piprapay_name_input")
            )

            OutlinedTextField(
                value = emailOrMobile,
                onValueChange = { emailOrMobile = it },
                label = { Text(if (isBn) "মোবাইল নম্বর অথবা ইমেইল" else "Mobile Number or Email") },
                leadingIcon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null) },
                placeholder = { Text("017XXXXXXXX or you@email.com") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("piprapay_contact_input")
            )

            if (!pipraPayUiState.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = pipraPayUiState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Primary Pay Button
            Button(
                onClick = {
                    onStartAutoDeposit(parsedAmount, fullName.trim(), emailOrMobile.trim(), selectedMethod.label)
                },
                enabled = isAmountValid && !isCreating && pipraPayUiState.isApiKeyConfigured,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("piprapay_pay_now_button")
            ) {
                if (isCreating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (isBn) "${selectedMethod.label} চেকআউট খোলা হচ্ছে..." else "Opening ${selectedMethod.label} Checkout...",
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isBn) "${selectedMethod.label} দিয়ে ৳${parsedAmount.toInt()} পেমেন্ট করুন"
                        else "Pay ৳${parsedAmount.toInt()} via ${selectedMethod.label}",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Secured by PipraPay • ${pipraPayConfig.baseUrl.removePrefix("https://")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}
