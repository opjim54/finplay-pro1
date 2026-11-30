package com.example.ui.screens.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoDelete
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.games.PlayWalletRepository
import com.example.data.local.PlayWalletRequestEntity
import com.example.data.local.WalletRequestStatus
import com.example.data.local.WalletRequestType
import com.example.domain.DateTimeUtil
import com.example.ui.theme.LocalMidnightRoyalColors
import java.util.Locale

private enum class HistoryTypeFilter { ALL, DEPOSIT, WITHDRAW }
private enum class HistoryStatusFilter { ALL, PENDING, COMPLETED, FAILED }

private fun PlayWalletRequestEntity.normalizedStatus(): HistoryStatusFilter = when (status) {
    WalletRequestStatus.PENDING -> HistoryStatusFilter.PENDING
    WalletRequestStatus.APPROVED, WalletRequestStatus.PAID -> HistoryStatusFilter.COMPLETED
    WalletRequestStatus.REJECTED -> HistoryStatusFilter.FAILED
}

private fun formatHistoryAmount(amount: Double): String =
    if (amount % 1.0 == 0.0) "৳${amount.toLong()}" else "৳${String.format(Locale.US, "%.2f", amount)}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletTransactionHistoryScreen(
    requests: List<PlayWalletRequestEntity>,
    isBn: Boolean,
    onPruneOldHistory: () -> Unit,
    onBack: () -> Unit
) {
    val royal = LocalMidnightRoyalColors.current

    BackHandler(onBack = onBack)

    // Guarantee any transaction older than 30 days is immediately purged whenever this screen opens
    LaunchedEffect(Unit) {
        onPruneOldHistory()
    }

    var typeFilterName by rememberSaveable { mutableStateOf(HistoryTypeFilter.ALL.name) }
    var statusFilterName by rememberSaveable { mutableStateOf(HistoryStatusFilter.ALL.name) }

    val selectedType = remember(typeFilterName) {
        runCatching { HistoryTypeFilter.valueOf(typeFilterName) }.getOrDefault(HistoryTypeFilter.ALL)
    }
    val selectedStatus = remember(statusFilterName) {
        runCatching { HistoryStatusFilter.valueOf(statusFilterName) }.getOrDefault(HistoryStatusFilter.ALL)
    }

    val recentThirtyDayRequests = remember(requests) {
        val cutoff = System.currentTimeMillis() - PlayWalletRepository.WALLET_HISTORY_RETENTION_MS
        requests
            .filter { it.createdAt >= cutoff }
            .sortedByDescending { it.createdAt }
    }

    val completedDepositTotal = remember(recentThirtyDayRequests) {
        recentThirtyDayRequests
            .filter { it.requestType == WalletRequestType.DEPOSIT && it.normalizedStatus() == HistoryStatusFilter.COMPLETED }
            .sumOf { it.amount }
    }
    val completedWithdrawTotal = remember(recentThirtyDayRequests) {
        recentThirtyDayRequests
            .filter { it.requestType == WalletRequestType.WITHDRAW && it.normalizedStatus() == HistoryStatusFilter.COMPLETED }
            .sumOf { it.amount }
    }
    val pendingCount = remember(recentThirtyDayRequests) {
        recentThirtyDayRequests.count { it.normalizedStatus() == HistoryStatusFilter.PENDING }
    }

    val filteredList = remember(recentThirtyDayRequests, selectedType, selectedStatus) {
        recentThirtyDayRequests.filter { req ->
            val typeOk = when (selectedType) {
                HistoryTypeFilter.ALL -> true
                HistoryTypeFilter.DEPOSIT -> req.requestType == WalletRequestType.DEPOSIT
                HistoryTypeFilter.WITHDRAW -> req.requestType == WalletRequestType.WITHDRAW
            }
            val statusOk = when (selectedStatus) {
                HistoryStatusFilter.ALL -> true
                else -> req.normalizedStatus() == selectedStatus
            }
            typeOk && statusOk
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(royal.bgMain)
            .safeDrawingPadding()
            .testTag("wallet_transaction_history_screen"),
        containerColor = royal.bgMain,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = royal.bgSecondary,
                    titleContentColor = royal.textPrimary,
                    navigationIconContentColor = royal.textPrimary
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = royal.gold
                        )
                        Column {
                            Text(
                                text = if (isBn) "ট্রানজেকশন হিস্ট্রি" else "Transaction History",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = if (isBn) "ডিপোজিট ও উইথড্রয়াল (শেষ ৩০ দিন)" else "Deposits & Withdrawals (Last 30 Days)",
                                style = MaterialTheme.typography.labelSmall,
                                color = royal.textSecondary
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("transaction_history_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (isBn) "ফিরে যান" else "Back"
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 30-Day Automatic Deletion Policy Banner
                item(key = "retention_notice") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = royal.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, royal.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("transaction_history_retention_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoDelete,
                                contentDescription = null,
                                tint = royal.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (isBn) {
                                    "অটো ক্লিনআপ চালু: ৩০ দিনের বেশি পুরোনো সকল ডিপোজিট ও উইথড্রয়াল হিস্ট্রি স্বয়ংক্রিয়ভাবে মুছে যাবে।"
                                } else {
                                    "Auto-cleanup active: Deposit & withdrawal history older than 30 days is automatically deleted."
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = royal.textPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // 3-Tile Summary Header
                item(key = "summary_tiles") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistorySummaryTile(
                            label = if (isBn) "ডিপোজিট" else "Deposits",
                            value = "+${formatHistoryAmount(completedDepositTotal)}",
                            accent = Color(0xFF16A34A),
                            modifier = Modifier.weight(1f)
                        )
                        HistorySummaryTile(
                            label = if (isBn) "উইথড্রয়াল" else "Withdrawals",
                            value = "-${formatHistoryAmount(completedWithdrawTotal)}",
                            accent = Color(0xFFF59E0B),
                            modifier = Modifier.weight(1f)
                        )
                        HistorySummaryTile(
                            label = if (isBn) "পেন্ডিং" else "Pending",
                            value = pendingCount.toString(),
                            accent = royal.primary,
                            modifier = Modifier.weight(0.75f)
                        )
                    }
                }

                // Type Filter Row
                item(key = "type_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryTypeFilter.entries.forEach { filter ->
                            val selected = selectedType == filter
                            val label = when (filter) {
                                HistoryTypeFilter.ALL -> if (isBn) "সবগুলো" else "All Types"
                                HistoryTypeFilter.DEPOSIT -> if (isBn) "ডিপোজিট" else "Deposits"
                                HistoryTypeFilter.WITHDRAW -> if (isBn) "উইথড্রয়াল" else "Withdrawals"
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { typeFilterName = filter.name },
                                label = { Text(label, fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = royal.surfaceCard,
                                    labelColor = royal.textSecondary,
                                    selectedContainerColor = royal.primary,
                                    selectedLabelColor = royal.onPrimary
                                ),
                                modifier = Modifier.testTag("history_type_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }

                // Status Filter Row (Pending, Completed, Failed)
                item(key = "status_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryStatusFilter.entries.forEach { filter ->
                            val selected = selectedStatus == filter
                            val label = when (filter) {
                                HistoryStatusFilter.ALL -> if (isBn) "সব স্ট্যাটাস" else "All Status"
                                HistoryStatusFilter.PENDING -> if (isBn) "পেন্ডিং" else "Pending"
                                HistoryStatusFilter.COMPLETED -> if (isBn) "সম্পন্ন" else "Completed"
                                HistoryStatusFilter.FAILED -> if (isBn) "ব্যর্থ" else "Failed"
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { statusFilterName = filter.name },
                                label = { Text(label, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = royal.surfaceCard,
                                    labelColor = royal.textSecondary,
                                    selectedContainerColor = royal.gold,
                                    selectedLabelColor = Color(0xFF141005)
                                ),
                                modifier = Modifier.testTag("history_status_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }

                if (filteredList.isEmpty()) {
                    item(key = "empty_history") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = royal.surfaceCard,
                            border = BorderStroke(1.dp, royal.borderDefault),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("transaction_history_empty_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = royal.textMuted,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = if (isBn) "কোনো লেনদেন পাওয়া যায়নি" else "No Transactions Found",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = royal.textPrimary
                                )
                                Text(
                                    text = if (isBn) {
                                        "আপনার সাম্প্রতিক ৩০ দিনের ডিপোজিট ও উইথড্রয়াল এখানে স্ট্যাটাস ও সময়সহ দেখাবে।"
                                    } else {
                                        "Your deposits and withdrawals from the past 30 days will appear here with status and timestamps."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = royal.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(filteredList, key = { "wallet_hist_${it.id}" }) { req ->
                        WalletHistoryTransactionCard(req = req, isBn = isBn)
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun HistorySummaryTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val royal = LocalMidnightRoyalColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = royal.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WalletHistoryTransactionCard(
    req: PlayWalletRequestEntity,
    isBn: Boolean
) {
    val royal = LocalMidnightRoyalColors.current
    val isDeposit = req.requestType == WalletRequestType.DEPOSIT
    val isPipraPay = req.transactionId.startsWith("PP:", ignoreCase = true)
    val normStatus = req.normalizedStatus()

    val (statusLabel, statusColor, statusIcon) = when (normStatus) {
        HistoryStatusFilter.PENDING -> Triple(
            if (isBn) "পেন্ডিং" else "Pending",
            Color(0xFFD97706),
            Icons.Default.Schedule
        )
        HistoryStatusFilter.COMPLETED -> Triple(
            if (isBn) "সম্পন্ন" else "Completed",
            Color(0xFF16A34A),
            Icons.Default.CheckCircle
        )
        HistoryStatusFilter.FAILED -> Triple(
            if (isBn) "ব্যর্থ" else "Failed",
            Color(0xFFDC2626),
            Icons.Default.Cancel
        )
        HistoryStatusFilter.ALL -> Triple("", royal.textMuted, Icons.Default.Schedule)
    }

    val directionColor = if (isDeposit) Color(0xFF16A34A) else Color(0xFFF59E0B)
    val amountPrefix = if (isDeposit) "+" else "-"
    val typeTitle = if (isDeposit) {
        if (isBn) "ডিপোজিট" else "Deposit"
    } else {
        if (isBn) "উইথড্রয়াল" else "Withdrawal"
    }
    val channelBadge = if (isPipraPay) "PipraPay Auto • ${req.channel.name}" else req.channel.name

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, royal.borderDefault),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wallet_history_item_${req.id}")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(directionColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isDeposit) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                            contentDescription = typeTitle,
                            tint = directionColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = typeTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = royal.textPrimary
                            )
                            if (isPipraPay) {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = "PipraPay Auto",
                                    tint = Color(0xFF16A34A),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = channelBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = royal.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "$amountPrefix${formatHistoryAmount(req.amount)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = directionColor
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = statusColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = statusIcon,
                                contentDescription = statusLabel,
                                tint = statusColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                    }
                }
            }

            // Account / TrxID & Timestamp Footer
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = royal.surfaceElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (req.accountNumber.isNotBlank()) {
                        Text(
                            text = if (isDeposit) {
                                "${if (isBn) "সেন্ডার" else "Sender"}: ${req.accountNumber}"
                            } else {
                                "${if (isBn) "রিসিভার" else "Receiver"}: ${req.accountNumber}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = royal.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (req.transactionId.isNotBlank()) {
                        Text(
                            text = "Ref / TrxID: ${req.transactionId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = royal.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (req.adminNote.isNotBlank()) {
                        Text(
                            text = req.adminNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = royal.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = DateTimeUtil.formatDateTime(req.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = royal.textMuted
                    )
                }
            }
        }
    }
}
