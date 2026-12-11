package com.example.ui.screens.games

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.games.FirestoreMultiplayerRepository
import com.example.data.local.TournamentTierConfigEntity
import com.example.domain.games.GameSoundEffect
import com.example.domain.games.GameSoundEngine
import com.example.ui.theme.LocalMidnightRoyalColors

enum class GameLaunchMode {
    OFFLINE,
    BOT,
    FRIENDS_HOST,
    FRIENDS_JOIN,
    ONLINE_MULTIPLAYER,
    TOURNAMENT
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GameLobbyModalSheet(
    game: ArenaGameId,
    gStrings: GameUiStrings,
    tournamentTiers: List<TournamentTierConfigEntity>,
    userWalletBalance: Double,
    seatStatus: com.example.data.games.FirestoreMultiplayerRepository.LiveGameSeatStatus? = null,
    onDismiss: () -> Unit,
    onLaunchGame: (mode: GameLaunchMode, botAccuracy: Int, tierEntryFee: Double, tierWinPrize: Double, roomCode: String?) -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    val darkOverlay = Color(0xFF0B1220)
    val goldOnDark = Color(0xFFF5C76A)
    var showEntryFeeSlots by remember(game) { mutableStateOf(false) }
    val defaultBotAccForGame = remember(game) {
        when (game) {
            ArenaGameId.CARROM -> 95
            ArenaGameId.STRIKE_ARENA -> 42
            ArenaGameId.CAR_RACING -> 55
            ArenaGameId.BADMINTON -> 70
            else -> 75
        }
    }
    var botAccuracy by remember(game) { mutableIntStateOf(defaultBotAccForGame) }
    var joinRoomCodeInput by remember { mutableStateOf("") }
    var showJoinRoomField by remember { mutableStateOf(false) }

    val bannerRes = gStrings.bannerResFor(game)
    val iconRes = gStrings.iconResFor(game)
    val gameTitle = gStrings.gameTitle(game)
    val gameSubtitle = gStrings.gameSubtitle(game)
    val gameBadge = gStrings.gameBadge(game)

    val gameTiers = remember(tournamentTiers, game) {
        val configured = tournamentTiers
            .filter { it.gameId.equals(game.name, ignoreCase = true) && it.isEnabled }
            .sortedBy { it.entryFee }
        if (configured.isNotEmpty()) {
            configured
        } else {
            listOf(
                TournamentTierConfigEntity(gameId = game.name, tierLabel = "Practice", entryFee = 0.0, winPrize = 0.0, isEnabled = true, sortOrder = 0),
                TournamentTierConfigEntity(gameId = game.name, tierLabel = "Bronze", entryFee = 20.0, winPrize = 36.0, isEnabled = true, sortOrder = 1),
                TournamentTierConfigEntity(gameId = game.name, tierLabel = "Silver", entryFee = 50.0, winPrize = 90.0, isEnabled = true, sortOrder = 2),
                TournamentTierConfigEntity(gameId = game.name, tierLabel = "Gold", entryFee = 100.0, winPrize = 180.0, isEnabled = true, sortOrder = 3),
                TournamentTierConfigEntity(gameId = game.name, tierLabel = "Diamond", entryFee = 250.0, winPrize = 450.0, isEnabled = true, sortOrder = 4)
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = royal.bgSecondary,
        contentColor = royal.textPrimary,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp)
        ) {
            // 1. Cinematic 3D Banner Header + Realistic 3D Game Icon Medallion
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            ) {
                Image(
                    painter = painterResource(id = bannerRes),
                    contentDescription = "$gameTitle Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Cinematic Vignette for readable white overlay text
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to darkOverlay.copy(alpha = 0.22f),
                                    0.48f to darkOverlay.copy(alpha = 0.58f),
                                    0.85f to darkOverlay.copy(alpha = 0.94f),
                                    1.0f to darkOverlay
                                )
                            )
                        )
                )

                // Close Button
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(40.dp)
                        .background(darkOverlay.copy(alpha = 0.72f), CircleShape)
                        .border(1.dp, goldOnDark.copy(alpha = 0.55f), CircleShape)
                        .testTag("lobby_close_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }

                // Wallet Balance Pill (Top-Left)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = darkOverlay.copy(alpha = 0.80f),
                    border = BorderStroke(1.dp, goldOnDark.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            tint = goldOnDark,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "৳${userWalletBalance.toInt()}",
                            color = goldOnDark,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                    }
                }

                // Realistic 3D Icon + Title & Badge at Bottom
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .shadow(10.dp, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .border(
                                width = 2.dp,
                                brush = Brush.linearGradient(listOf(goldOnDark, Color(0xFF258BFF), Color(0xFFD9A23D))),
                                shape = RoundedCornerShape(18.dp)
                            )
                    ) {
                        Image(
                            painter = painterResource(id = iconRes),
                            contentDescription = "$gameTitle 3D Icon",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = goldOnDark.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, goldOnDark.copy(alpha = 0.7f))
                        ) {
                            Text(
                                text = gameBadge,
                                color = goldOnDark,
                                fontWeight = FontWeight.Black,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = gameTitle,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = Color.White,
                            maxLines = 1
                        )
                        Text(
                            text = gameSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD7E9FF),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // =================================================================
                // MODE 1 (FIRST & PRIMARY): PLAY & EARN -> OPENS ENTRY FEE SLOTS
                // =================================================================
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = royal.surfaceCard,
                    border = BorderStroke(
                        width = if (showEntryFeeSlots) 2.dp else 1.5.dp,
                        brush = Brush.linearGradient(listOf(royal.gold, royal.primary, royal.goldDeep))
                    ),
                    shadowElevation = if (royal.isDark) 4.dp else 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                    showEntryFeeSlots = !showEntryFeeSlots
                                }
                                .testTag("lobby_play_and_earn_header"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(listOf(royal.gold, royal.goldDeep))
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.EmojiEvents,
                                    contentDescription = "Play & Earn",
                                    tint = if (royal.isDark) Color(0xFF141005) else Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (gStrings.isBn) "প্লে অ্যান্ড আর্ন (Play & Earn)" else "Play & Earn",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.ExtraBold
                                        ),
                                        color = royal.gold
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = royal.successSoft,
                                        border = BorderStroke(1.dp, royal.success.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = "VIP",
                                            color = royal.success,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = if (gStrings.isBn) "এন্ট্রি ফি স্লট বেছে নিন • জিতলে ইনস্ট্যান্ট উইনিং প্রাইজ ও ১০০% ক্যাশব্যাক"
                                    else "Tap to open Entry Fee Slots • Instant Cash Prizes & 100% Cashback",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = royal.textSecondary
                                )
                            }
                            Icon(
                                imageVector = if (showEntryFeeSlots) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showEntryFeeSlots) "Hide slots" else "Show entry fee slots",
                                tint = royal.gold,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        if (!showEntryFeeSlots) {
                            Button(
                                onClick = {
                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                    showEntryFeeSlots = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = royal.gold,
                                    contentColor = if (royal.isDark) Color(0xFF141005) else Color.White
                                ),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("lobby_play_and_earn_btn")
                            ) {
                                Icon(Icons.Default.EmojiEvents, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (gStrings.isBn) "Play & Earn • এন্ট্রি ফি স্লট দেখুন" else "Play & Earn • Choose Entry Fee Slot",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = showEntryFeeSlots,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = royal.successSoft,
                                    border = BorderStroke(1.dp, royal.success.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Shield,
                                            contentDescription = null,
                                            tint = royal.success,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = if (gStrings.isBn) "হারলেও ১০০% এন্ট্রি ফি গেম ওয়ালেটে ক্যাশব্যাক! স্লট সিলেক্ট করুন:"
                                            else "100% Entry Fee Cashback on Loss! Select your Entry Fee Slot:",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = royal.success
                                        )
                                    }
                                }

                                gameTiers.forEach { tier ->
                                    val isFree = tier.entryFee <= 0.0
                                    val canAfford = isFree || userWalletBalance >= tier.entryFee
                                    val tierAccent = when {
                                        isFree -> royal.success
                                        tier.entryFee >= 200.0 -> royal.info
                                        tier.entryFee >= 100.0 -> royal.gold
                                        tier.entryFee >= 50.0 -> royal.primary
                                        else -> royal.warning
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = royal.surfaceElevated,
                                        border = BorderStroke(
                                            1.dp,
                                            tierAccent.copy(alpha = if (canAfford) 0.55f else 0.25f)
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("play_earn_slot_${tier.entryFee.toInt()}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = "${tier.tierLabel} Slot",
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 14.sp,
                                                        color = tierAccent
                                                    )
                                                    if (!isFree) {
                                                        Surface(
                                                            shape = RoundedCornerShape(50),
                                                            color = royal.goldSoft
                                                        ) {
                                                            Text(
                                                                text = "WIN ৳${tier.winPrize.toInt()}",
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Black,
                                                                color = royal.gold,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = if (isFree) {
                                                        if (gStrings.isBn) "ফ্রি প্র্যাকটিস • কোন এন্ট্রি ফি নেই" else "Free Practice • Zero Entry Fee"
                                                    } else {
                                                        if (gStrings.isBn) "এন্ট্রি: ৳${tier.entryFee.toInt()}  ➔  জিতলে: ৳${tier.winPrize.toInt()}"
                                                        else "Entry: ৳${tier.entryFee.toInt()}  ➔  Win Prize: ৳${tier.winPrize.toInt()}"
                                                    },
                                                    fontSize = 12.sp,
                                                    color = royal.textSecondary,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }

                                            Spacer(Modifier.width(8.dp))

                                            Button(
                                                onClick = {
                                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                                    onLaunchGame(
                                                        GameLaunchMode.TOURNAMENT,
                                                        botAccuracy,
                                                        tier.entryFee,
                                                        tier.winPrize,
                                                        null
                                                    )
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isFree) royal.success else royal.gold,
                                                    contentColor = if (isFree || !royal.isDark) Color.White else Color(0xFF141005)
                                                ),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .height(38.dp)
                                                    .testTag("play_earn_enter_${tier.entryFee.toInt()}")
                                            ) {
                                                Text(
                                                    text = if (isFree) {
                                                        if (gStrings.isBn) "ফ্রি খেলুন" else "Play Free"
                                                    } else {
                                                        if (gStrings.isBn) "খেলুন ৳${tier.entryFee.toInt()}" else "Enter ৳${tier.entryFee.toInt()}"
                                                    },
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Section Divider for Other Modes
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (gStrings.isBn) "অন্যান্য গেম মোড" else "MORE GAME MODES",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = royal.primary,
                        letterSpacing = 1.sp
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(royal.borderDefault)
                    )
                }

                // ---- MODE 2: ONLINE MULTIPLAYER (DYNAMIC PER-GAME SESSION CAP) ----
                val gameSeatCap = seatStatus?.sessionCapPerMatch
                    ?: FirestoreMultiplayerRepository.quickMatchSeatCap(game.name)
                val capBnDigits = gameSeatCap.toString()
                    .replace('0', '০').replace('1', '১').replace('2', '২').replace('3', '৩')
                    .replace('4', '৪').replace('5', '৫').replace('6', '৬').replace('7', '৭')
                    .replace('8', '৮').replace('9', '৯')
                val sessionInfoText = remember(seatStatus, gameSeatCap, gStrings.isBn) {
                    if (seatStatus != null && seatStatus.activeSessions.isNotEmpty()) {
                        val sSummary = seatStatus.activeSessions.take(2).joinToString(" • ") { s ->
                            "S#${s.sessionNumber}: ${s.occupiedSeats}/${s.maxSeats}"
                        }
                        if (gStrings.isBn) {
                            "$sSummary • পূর্ণ হলে অটো Session #${seatStatus.nextOpenSessionNumber} খুলবে (Max ${gameSeatCap}P/সেশন)"
                        } else {
                            "$sSummary • Auto-opens Session #${seatStatus.nextOpenSessionNumber} when full (${gameSeatCap}P Cap)"
                        }
                    } else {
                        if (gStrings.isBn) {
                            "প্রতি সেশনে ম্যাক্স $capBnDigits জন • একটি সেশন পূর্ণ হলে অটোমেটিক Session #2, #3 খুলবে!"
                        } else {
                            "Max $gameSeatCap Players per Session • Full sessions auto-roll into Session #2, #3 (3x Coins!)"
                        }
                    }
                }
                val onlineModeTitle = if (gStrings.isBn) {
                    if (gameSeatCap == 2) "অনলাইন মাল্টিপ্লেয়ার (৩x কয়েন • ১v১ ২P)"
                    else "অনলাইন মাল্টিপ্লেয়ার (৩x কয়েন • ${capBnDigits}P সেশন)"
                } else {
                    if (gameSeatCap == 2) "Online Multiplayer (1v1 2P • 3x Coins!)"
                    else "Online Multiplayer (${gameSeatCap}P Session • 3x Coins!)"
                }
                PremiumModeCard(
                    icon = Icons.Default.Public,
                    title = onlineModeTitle,
                    description = sessionInfoText,
                    accentColor = royal.primary,
                    buttonText = if (gStrings.isBn) "অনলাইন খুঁজুন" else "Quick Match",
                    onClick = {
                        GameSoundEngine.play(GameSoundEffect.TAP)
                        onLaunchGame(GameLaunchMode.ONLINE_MULTIPLAYER, botAccuracy, 0.0, 0.0, null)
                    }
                )

                // ---- MODE 3: PLAY WITH AI BOT ----
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = royal.surfaceCard,
                    border = BorderStroke(1.dp, royal.borderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(royal.successSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.SmartToy, contentDescription = null, tint = royal.success)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (gStrings.isBn) "স্মার্ট এআই বট (AI Bot • +২৫ জয় কয়েন)" else "Play with AI Bot (+25 Win Coins)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = royal.textPrimary
                                )
                                Text(
                                    if (gStrings.isBn) "অফলাইনেও কয়েন পাবেন! কাস্টম ডিফিকাল্টি বেছে নিয়ে খেলুন" else "Earn Game Coins even offline! Challenge adaptive AI bots",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = royal.textSecondary
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        val botDifficultyChoices = remember(game, gStrings.isBn) {
                            when (game) {
                                ArenaGameId.STRIKE_ARENA -> listOf(
                                    42 to (if (gStrings.isBn) "নুব বট (Noob)" else "Noob Bot"),
                                    65 to (if (gStrings.isBn) "মধ্যম" else "Medium"),
                                    90 to (if (gStrings.isBn) "প্রো" else "Hard")
                                )
                                // accuracy -> badminton AI level: <45 Beginner, <60 Easy, <75 Medium, <90 Hard, else Professional
                                ArenaGameId.BADMINTON -> listOf(
                                    55 to (if (gStrings.isBn) "সহজ" else "Easy"),
                                    70 to (if (gStrings.isBn) "মধ্যম" else "Medium"),
                                    85 to (if (gStrings.isBn) "কঠিন" else "Hard"),
                                    95 to (if (gStrings.isBn) "প্রফেশনাল 🔥" else "Professional 🔥")
                                )
                                ArenaGameId.CAR_RACING -> listOf(
                                    45 to (if (gStrings.isBn) "ক্যাজুয়াল রেসার" else "Casual AI"),
                                    55 to (if (gStrings.isBn) "হাইওয়ে প্রো" else "Pro AI"),
                                    90 to (if (gStrings.isBn) "অ্যাপেক্স লেজেন্ড 🔥" else "Apex Legend 🔥")
                                )
                                else -> listOf(
                                    65 to (if (gStrings.isBn) "মধ্যম" else "Medium"),
                                    85 to (if (gStrings.isBn) "কঠিন" else "Hard"),
                                    95 to (if (gStrings.isBn) "গ্র্যান্ডমাস্টার 🔥" else "Grandmaster 🔥")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            botDifficultyChoices.forEach { (acc, label) ->
                                FilterChip(
                                    selected = botAccuracy == acc,
                                    onClick = {
                                        GameSoundEngine.play(GameSoundEffect.TAP)
                                        botAccuracy = acc
                                    },
                                    label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = royal.surfaceElevated,
                                        labelColor = royal.textSecondary,
                                        selectedContainerColor = royal.primary,
                                        selectedLabelColor = royal.onPrimary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = botAccuracy == acc,
                                        borderColor = royal.borderDefault,
                                        selectedBorderColor = royal.primary
                                    )
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Button(
                            onClick = {
                                GameSoundEngine.play(GameSoundEffect.TAP)
                                onLaunchGame(GameLaunchMode.BOT, botAccuracy, 0.0, 0.0, null)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = royal.primary,
                                contentColor = royal.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lobby_start_bot_btn")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (gStrings.isBn) "বট ম্যাচ শুরু করুন" else "Start Bot Match",
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                // ---- MODE 4: PLAY WITH FRIENDS (PRIVATE ROOM) ----
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = royal.surfaceCard,
                    border = BorderStroke(1.dp, royal.borderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(royal.goldSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Group, contentDescription = null, tint = royal.gold)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (gStrings.isBn) "বন্ধুদের ইনভাইট করে খেলুন (৩x কয়েন!)" else "Play with Friends (3x Coins Bonus!)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = royal.textPrimary
                                )
                                Text(
                                    if (gStrings.isBn) "রুম কোড শেয়ার করে বন্ধুদের সাথে খেললে ৩ গুণ বেশি (+৭৫/+২০) কয়েন পাবেন" else "Invite friends with a Room Code to earn 3x Game Coins (+75 Win / +20 Play)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = royal.textSecondary
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                    val generatedCode = "${game.name.take(3)}-${(1000..9999).random()}"
                                    onLaunchGame(GameLaunchMode.FRIENDS_HOST, botAccuracy, 0.0, 0.0, generatedCode)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = royal.gold,
                                    contentColor = if (royal.isDark) Color(0xFF141005) else Color.White
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (gStrings.isBn) "রুম তৈরি" else "Create Room", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                    showJoinRoomField = !showJoinRoomField
                                },
                                border = BorderStroke(1.dp, royal.borderStrong),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.textPrimary),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.MeetingRoom, contentDescription = null, modifier = Modifier.size(16.dp), tint = royal.gold)
                                Spacer(Modifier.width(4.dp))
                                Text(if (gStrings.isBn) "কোড জয়েন" else "Join Code", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        AnimatedVisibility(visible = showJoinRoomField) {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                                OutlinedTextField(
                                    value = joinRoomCodeInput,
                                    onValueChange = { raw ->
                                        joinRoomCodeInput = raw.filter(Char::isLetterOrDigit).uppercase().take(6)
                                    },
                                    label = { Text(if (gStrings.isBn) "৬-অক্ষরের রুম কোড" else "Enter 6-Char Room Code") },
                                    placeholder = { Text("e.g. A7K9P2") },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = royal.textPrimary,
                                        unfocusedTextColor = royal.textPrimary,
                                        focusedBorderColor = royal.primary,
                                        unfocusedBorderColor = royal.borderDefault,
                                        focusedLabelColor = royal.primary,
                                        unfocusedLabelColor = royal.textSecondary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        val clean = joinRoomCodeInput.filter(Char::isLetterOrDigit).uppercase()
                                        if (clean.length == 6) {
                                            GameSoundEngine.play(GameSoundEffect.TAP)
                                            onLaunchGame(GameLaunchMode.FRIENDS_JOIN, botAccuracy, 0.0, 0.0, clean)
                                        }
                                    },
                                    enabled = joinRoomCodeInput.length == 6,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = royal.primary,
                                        contentColor = royal.onPrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (gStrings.isBn) "রুমে প্রবেশ করুন" else "Enter Room Now", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }

                // ---- MODE 5: OFFLINE PASS & PLAY ----
                PremiumModeCard(
                    icon = Icons.Default.PhoneAndroid,
                    title = if (gStrings.isBn) "অফলাইন পাস অ্যান্ড প্লে (+২৫ জয় কয়েন)" else "Offline Pass & Play (+25 Win Coins)",
                    description = if (gStrings.isBn) "ইন্টারনেট ছাড়াই একই ফোনে খেলুন এবং গেম কয়েন জিতুন" else "Play locally offline and still earn +25/+8 Game Coins per match",
                    accentColor = royal.success,
                    buttonText = if (gStrings.isBn) "অফলাইন" else "Play Local",
                    onClick = {
                        GameSoundEngine.play(GameSoundEffect.TAP)
                        onLaunchGame(GameLaunchMode.OFFLINE, botAccuracy, 0.0, 0.0, null)
                    }
                )
            }
        }
    }
}

@Composable
private fun PremiumModeCard(
    icon: ImageVector,
    title: String,
    description: String,
    accentColor: Color,
    buttonText: String,
    onClick: () -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, royal.borderDefault),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accentColor)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = royal.textPrimary)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = royal.textSecondary,
                    maxLines = 2
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(38.dp)
            ) {
                Text(buttonText, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
