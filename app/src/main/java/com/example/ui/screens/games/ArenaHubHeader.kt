package com.example.ui.screens.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PlayWalletEntity
import com.example.ui.theme.LocalMidnightRoyalColors

/**
 * One clean premium card at the top of the Games hub:
 * avatar + name (tap to rename) + Strike rank, and the three wallet balances in a single row.
 * Replaces the old stack of hero banner + rank card + wallet strip (less scrolling, less noise).
 */
@Composable
fun ArenaHubHeaderCard(
    playerName: String,
    avatarGlyph: String,
    nameChangeCharges: Int,
    wallet: PlayWalletEntity,
    totalGames: Int,
    isBn: Boolean,
    onChangeName: () -> Unit,
    onOpenWallet: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { StrikeRankStore.load(context) }
    val rank by StrikeRankStore.state.collectAsState()
    val rankColor = Color(rank.rank.color)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, Brush.linearGradient(listOf(Color(0xFFF5C76A), Color(0x33F5C76A), Color(0xFF7C3AED)))),
        modifier = Modifier.fillMaxWidth().testTag("arena_hub_header")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1B1036), Color(0xFF0E1A3A), Color(0xFF0A2533))
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Row 1: avatar · name · rank
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFFF5C76A), Color(0xFFB45309))))
                        .border(2.dp, Color(0xFFFDE68A), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = avatarGlyph, fontSize = 26.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onChangeName)
                            .testTag("arena_hero_name_change_btn")
                    ) {
                        Text(
                            text = playerName,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (nameChangeCharges > 0) "✏️ $nameChangeCharges" else "✏️",
                            color = Color(0xFFF5C76A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StrikeRankInsignia(level = rank.rank.level, size = 20.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${rank.rank.title} · Lv ${rank.rank.level}",
                            color = rankColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    LinearProgressIndicator(
                        progress = { rank.fraction },
                        color = Color(0xFFF59E0B),
                        trackColor = Color(0x33FFFFFF),
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0x2622C58B),
                    border = BorderStroke(1.dp, Color(0x8022C58B))
                ) {
                    Text(
                        text = if (isBn) "● ${totalGames} গেম" else "● $totalGames games",
                        color = Color(0xFF86EFAC),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // Row 2: wallets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x33000000))
                    .clickable(onClick = onOpenWallet)
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WalletPill(if (isBn) "টুর্নামেন্ট" else "Tournament", wallet.tournamentBalance, Color(0xFF38BDF8), Modifier.weight(1f))
                DividerDot()
                WalletPill(if (isBn) "উইনিং" else "Winning", wallet.winningBalance, Color(0xFF22C58B), Modifier.weight(1f))
                DividerDot()
                WalletPill(if (isBn) "গেম কয়েন" else "Game Coins", wallet.gameBalance, Color(0xFFF5C76A), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WalletPill(label: String, amount: Double, accent: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = Color(0xFF94A3B8), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            text = "৳" + String.format(java.util.Locale.US, "%,.0f", amount),
            color = accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
    }
}

@Composable
private fun DividerDot() {
    Box(
        Modifier
            .width(1.dp)
            .height(28.dp)
            .background(Color(0x33FFFFFF))
    )
}

/** Four big, clear shortcuts under the header — no more hunting through long cards. */
@Composable
fun ArenaQuickActionsRow(
    isBn: Boolean,
    onTournaments: () -> Unit,
    onWallet: () -> Unit,
    onArmory: () -> Unit,
    onLeaderboard: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        QuickTile("🏆", if (isBn) "টুর্নামেন্ট" else "Tournaments", listOf(Color(0xFFF59E0B), Color(0xFFB45309)), onTournaments, Modifier.weight(1f))
        QuickTile("💰", if (isBn) "ওয়ালেট" else "Wallet", listOf(Color(0xFF10B981), Color(0xFF047857)), onWallet, Modifier.weight(1f))
        QuickTile("🛡️", if (isBn) "আর্মারি" else "Armory", listOf(Color(0xFF8B5CF6), Color(0xFF5B21B6)), onArmory, Modifier.weight(1f))
        QuickTile("📊", if (isBn) "র‍্যাঙ্কিং" else "Ranking", listOf(Color(0xFF0EA5E9), Color(0xFF1D4ED8)), onLeaderboard, Modifier.weight(1f))
    }
}

@Composable
private fun QuickTile(icon: String, label: String, colors: List<Color>, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(colors.map { it.copy(alpha = 0.22f) }))
            .border(1.dp, colors.first().copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(colors)),
            contentAlignment = Alignment.Center
        ) {
            Text(icon, fontSize = 18.sp)
        }
        Text(text = label, color = colors.first(), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/** Small section title used to split the hub into clear blocks. */
@Composable
fun ArenaSectionTitle(title: String, subtitle: String? = null) {
    val royal = LocalMidnightRoyalColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Brush.verticalGradient(listOf(royal.gold, royal.primary)))
        )
        Spacer(Modifier.width(8.dp))
        Text(text = title, color = royal.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        if (subtitle != null) {
            Spacer(Modifier.weight(1f))
            Text(text = subtitle, color = royal.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
