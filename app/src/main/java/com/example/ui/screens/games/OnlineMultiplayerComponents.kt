package com.example.ui.screens.games

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.games.FirestoreMultiplayerRepository
import com.example.data.games.MultiplayerRoomDoc
import com.example.data.games.TournamentSettlementReceipt
import com.example.data.local.GameMatchResult
import com.example.domain.games.BallPoolEngine
import com.example.domain.games.BoardSkinPalette
import com.example.domain.games.CarromEngine
import com.example.domain.games.CarromMode
import com.example.domain.games.CarromPhase
import com.example.domain.games.CarromPieceType
import com.example.domain.games.CarromTurn
import com.example.domain.games.ChessEngine
import com.example.domain.games.ChessGameState
import com.example.domain.games.ChessOutcome
import com.example.domain.games.ConnectFourDisc
import com.example.domain.games.ConnectFourEngine
import com.example.domain.games.ConnectFourOutcome
import com.example.domain.games.ConnectFourState
import com.example.domain.games.GameSoundEffect
import com.example.domain.games.GameSoundEngine
import com.example.domain.games.LudoColor
import com.example.domain.games.LudoEngine
import com.example.domain.games.LudoPhase
import com.example.domain.games.OnlineMatchSerializer
import com.example.domain.games.PieceColor
import com.example.domain.games.PoolBallGroup
import com.example.domain.games.PoolPhase
import com.example.domain.games.PoolTurn
import com.example.domain.games.SholoGutiEngine
import com.example.domain.games.SholoGutiMove
import com.example.domain.games.SholoGutiOutcome
import com.example.domain.games.SholoGutiPlayer
import com.example.domain.games.SnakesLaddersEngine
import com.example.domain.games.SnakesPhase
import com.example.ui.theme.LocalMidnightRoyalColors
import com.example.ui.viewmodel.OnlineAuthProfile
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random

@Composable
fun OnlineMultiplayerLobbyCard(
    onlineAuth: OnlineAuthProfile?,
    avatarGlyph: String,
    selectedEntryFee: Double,
    recentRooms: List<MultiplayerRoomDoc>,
    isBusy: Boolean,
    gStrings: GameUiStrings,
    enabledGames: List<ArenaGameId> = ArenaGameId.entries,
    onSignInGoogle: () -> Unit,
    onSignOutOnline: () -> Unit,
    onCreatePrivateRoom: (ArenaGameId) -> Unit,
    onQuickMatch: (ArenaGameId) -> Unit,
    onJoinByCode: (String) -> Unit,
    onReopenRoom: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val royal = LocalMidnightRoyalColors.current
    var selectedGame by remember(enabledGames) { mutableStateOf(enabledGames.firstOrNull() ?: ArenaGameId.LUDO) }
    var joinCode by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, royal.borderDefault),
        shadowElevation = if (royal.isDark) 0.dp else 1.5.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Public, contentDescription = null, tint = royal.primary)
                    Column {
                        Text(
                            text = gStrings.onlineFriendsTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = royal.textPrimary
                        )
                        Text(
                            text = if (gStrings.isBn) "৩x গেম কয়েন বোনাস • লাইভ ১v১ ও ফ্রেন্ড রুম" else "3x Game Coins Bonus • Live 1v1 & Friend Rooms",
                            style = MaterialTheme.typography.labelSmall,
                            color = royal.success
                        )
                    }
                }
                if (onlineAuth != null) {
                    TextButton(onClick = onSignOutOnline) {
                        Text(
                            if (gStrings.isBn) "সাইন আউট" else "Sign out",
                            style = MaterialTheme.typography.labelSmall,
                            color = royal.gold
                        )
                    }
                }
            }

            if (onlineAuth == null) {
                Text(
                    text = gStrings.onlineSignInPrompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = royal.textSecondary
                )
                Button(
                    onClick = onSignInGoogle,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = royal.primary,
                        contentColor = royal.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("online_google_signin_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = royal.onPrimary)
                    } else {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(gStrings.signInWithGoogleLabel, fontWeight = FontWeight.ExtraBold)
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = royal.successSoft,
                    border = BorderStroke(1.dp, royal.success.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(royal.surfaceCard)
                                .border(1.5.dp, royal.gold, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!onlineAuth.photoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = onlineAuth.photoUrl,
                                    contentDescription = onlineAuth.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(avatarGlyph, fontSize = 18.sp)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                onlineAuth.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = royal.textPrimary
                            )
                            Text(
                                onlineAuth.email,
                                style = MaterialTheme.typography.labelSmall,
                                color = royal.textSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = royal.success.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, royal.success.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = if (gStrings.isBn) "● অনলাইন" else "● ONLINE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = royal.success,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Game selector chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    enabledGames.forEach { game ->
                        val selected = selectedGame == game
                        FilterChip(
                            selected = selected,
                            onClick = { selectedGame = game },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = royal.surfaceElevated,
                                labelColor = royal.textSecondary,
                                selectedContainerColor = royal.primary,
                                selectedLabelColor = royal.onPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = royal.borderDefault,
                                selectedBorderColor = royal.primary
                            ),
                            label = {
                                val cap = FirestoreMultiplayerRepository.quickMatchSeatCap(game.name)
                                Text(
                                    "${gStrings.gameTitle(game)} (${cap}P)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier.testTag("online_game_chip_${game.name.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onCreatePrivateRoom(selectedGame) },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = royal.gold,
                            contentColor = if (royal.isDark) Color(0xFF141005) else Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("online_create_room_btn")
                    ) {
                        Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(gStrings.createPrivateRoomLabel, maxLines = 1, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                    }
                    Button(
                        onClick = { onQuickMatch(selectedGame) },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = royal.primary,
                            contentColor = royal.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("online_quick_match_btn")
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(gStrings.quickMatchLabel, maxLines = 1, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { joinCode = it.uppercase().take(6) },
                        label = { Text(gStrings.enterRoomCodeHint) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = royal.textPrimary,
                            unfocusedTextColor = royal.textPrimary,
                            focusedBorderColor = royal.primary,
                            unfocusedBorderColor = royal.borderDefault,
                            focusedLabelColor = royal.primary,
                            unfocusedLabelColor = royal.textSecondary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("online_join_code_input")
                    )
                    OutlinedButton(
                        onClick = {
                            if (joinCode.length == 6) onJoinByCode(joinCode)
                        },
                        enabled = !isBusy && joinCode.length == 6,
                        border = BorderStroke(1.dp, royal.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.textPrimary),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("online_join_room_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(16.dp), tint = royal.gold)
                        Spacer(Modifier.width(4.dp))
                        Text(gStrings.joinByCodeLabel, fontWeight = FontWeight.Bold)
                    }
                }

                if (selectedEntryFee > 0.0) {
                    Text(
                        text = if (gStrings.isBn) "টুর্নামেন্ট এন্ট্রি: ৳${selectedEntryFee.toInt()} • হারলে ১০০% গেম ওয়ালেটে ক্যাশব্যাক"
                        else "Tournament Stake: ৳${selectedEntryFee.toInt()} • 100% Loss Cashback to Game Wallet",
                        style = MaterialTheme.typography.labelSmall,
                        color = royal.gold,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val activeOrWaiting = recentRooms.filter { it.status == "WAITING" || it.status == "PLAYING" }
                if (activeOrWaiting.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (gStrings.isBn) "চলমান অনলাইন রুম" else "Active Online Rooms",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = royal.textPrimary
                        )
                        activeOrWaiting.take(3).forEach { rm ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = royal.surfaceElevated,
                                border = BorderStroke(1.dp, royal.borderDefault),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onReopenRoom(rm.roomCode) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${rm.gameType} • #${rm.roomCode}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = royal.textPrimary
                                    )
                                    Text(
                                        text = rm.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (rm.status == "PLAYING") royal.success else royal.gold,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnlineRoomLiveScreen(
    room: MultiplayerRoomDoc,
    localUid: String,
    skinPalette: BoardSkinPalette,
    settlementReceipt: TournamentSettlementReceipt?,
    gStrings: GameUiStrings,
    onSubmitMove: (
        roomCode: String,
        nextPayload: String,
        nextTurnUid: String,
        nextMoveCount: Int,
        summary: String,
        winnerUid: String,
        finished: Boolean
    ) -> Unit,
    onMatchFinished: (gameId: String, entryFee: Double, outcome: GameMatchResult) -> Unit,
    onLeaveOrForfeit: () -> Unit
) {
    val context = LocalContext.current
    val royal = LocalMidnightRoyalColors.current
    val isHost = room.hostUid == localUid
    val isMyTurn = room.status == "PLAYING" && room.turnUid == localUid
    val opponentUid = room.memberUids.firstOrNull { it != localUid } ?: room.hostUid
    var settledOnce by remember(room.roomCode) { mutableStateOf(false) }

    LaunchedEffect(room.status, room.winnerUid) {
        if (room.status == "FINISHED" && !settledOnce) {
            settledOnce = true
            val outcome = when (room.winnerUid) {
                localUid -> GameMatchResult.WIN
                "DRAW", "" -> GameMatchResult.DRAW
                else -> GameMatchResult.LOSS
            }
            GameSoundEngine.play(if (outcome == GameMatchResult.WIN) GameSoundEffect.WIN else GameSoundEffect.MOVE)
            onMatchFinished(room.gameType, room.entryFee, outcome)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live Match Header HUD
        Surface(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.2.dp, skinPalette.accentBorder.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.linearGradient(listOf(skinPalette.frameStart, skinPalette.frameEnd)))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val roomSeatCap = FirestoreMultiplayerRepository.quickMatchSeatCap(room.gameType)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                        Text(
                            text = "${room.gameType} • #${room.roomCode} (${room.memberUids.size}/${roomSeatCap}P)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                    IconButton(onClick = onLeaveOrForfeit, modifier = Modifier.size(32.dp).testTag("online_leave_room_btn")) {
                        Icon(Icons.Default.Close, contentDescription = "Leave room", tint = Color.White)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val roomSeatCap = FirestoreMultiplayerRepository.quickMatchSeatCap(room.gameType)
                    Text("P1: ${room.hostName}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1FAE5))
                    val opponentStatusText = when {
                        roomSeatCap > 2 && room.memberUids.size > 2 ->
                            if (gStrings.isBn) "${room.memberUids.size}/$roomSeatCap জন জয়েন করেছে" else "${room.memberUids.size}/${roomSeatCap}P Joined"
                        room.guestName.isNotBlank() -> "P2: ${room.guestName}"
                        else -> gStrings.waitingForFriendLabel
                    }
                    Text(
                        text = opponentStatusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFDE68A)
                    )
                }

                if (room.status == "PLAYING") {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isMyTurn) Color(0xFF10B981) else Color.White.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = if (isMyTurn) "✦ ${gStrings.yourTurnBadge} ✦" else gStrings.opponentTurnBadge,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Settlement Cashback / Prize / Coin Reward Banner
        if (settlementReceipt != null && settlementReceipt.creditedAmount > 0.0) {
            TournamentSettlementBanner(receipt = settlementReceipt, gStrings = gStrings)
        }

        when (room.status) {
            "WAITING" -> {
                val pulseTransition = rememberInfiniteTransition(label = "waiting_pulse")
                val pulseScale by pulseTransition.animateFloat(
                    initialValue = 0.94f,
                    targetValue = 1.06f,
                    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                    label = "pulse_scale"
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = royal.surfaceCard,
                    border = BorderStroke(1.dp, royal.borderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .graphicsLayer { scaleX = pulseScale; scaleY = pulseScale }
                                .clip(CircleShape)
                                .background(royal.primarySoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Wifi, contentDescription = null, tint = royal.primary, modifier = Modifier.size(32.dp))
                        }
                        Text(gStrings.waitingForFriendLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = royal.textPrimary)
                        Text(
                            text = room.roomCode,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 4.sp
                            ),
                            color = royal.gold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Room Code", room.roomCode))
                                    Toast.makeText(context, "Copied: ${room.roomCode}", Toast.LENGTH_SHORT).show()
                                },
                                border = BorderStroke(1.dp, royal.borderStrong),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.textPrimary)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = royal.gold)
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                            Button(
                                onClick = {
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Join my FynPlay Pro ${room.gameType} match for 3x Game Coins! Room Code: ${room.roomCode}"
                                        )
                                    }
                                    runCatching { context.startActivity(Intent.createChooser(share, gStrings.shareCodeLabel)) }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = royal.primary, contentColor = royal.onPrimary)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(gStrings.shareCodeLabel, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            "PLAYING", "FINISHED" -> {
                if (room.status == "FINISHED") {
                    val resultText = when (room.winnerUid) {
                        localUid -> if (gStrings.isBn) "🏆 অভিনন্দন! আপনি অনলাইন ম্যাচ জিতেছেন!" else "🏆 Victory! You won the Online Match!"
                        "DRAW", "" -> if (gStrings.isBn) "ম্যাচ ড্র হয়েছে!" else "Match ended in a Draw!"
                        else -> if (gStrings.isBn) "ম্যাচ শেষ — প্রতিপক্ষ জয়ী!" else "Match Finished — Opponent Won"
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = royal.surfaceElevated,
                        border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(resultText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = royal.gold)
                            Button(
                                onClick = onLeaveOrForfeit,
                                colors = ButtonDefaults.buttonColors(containerColor = royal.primary, contentColor = royal.onPrimary)
                            ) {
                                Text(if (gStrings.isBn) "এরিনায় ফিরে যান" else "Back to Arena", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Live Interactive Synced Board per Game Type (all 8 inbuilt games supported)
                when (room.gameType) {
                    "CHESS" -> OnlineChessBoard(
                        room = room,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        skinPalette = skinPalette,
                        onSubmitMove = onSubmitMove
                    )
                    "CONNECT_FOUR" -> OnlineConnectFourBoard(
                        room = room,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        skinPalette = skinPalette,
                        gStrings = gStrings,
                        onSubmitMove = onSubmitMove
                    )
                    "LUDO" -> OnlineLudoControlBoard(
                        room = room,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        skinPalette = skinPalette,
                        gStrings = gStrings,
                        onSubmitMove = onSubmitMove
                    )
                    "SHOLO_GUTI" -> OnlineSholoGutiBoard(
                        room = room,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        skinPalette = skinPalette,
                        onSubmitMove = onSubmitMove
                    )
                    "SNAKES_LADDERS" -> OnlineSnakesLaddersBoard(
                        room = room,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        skinPalette = skinPalette,
                        gStrings = gStrings,
                        onSubmitMove = onSubmitMove
                    )
                    "CARROM" -> OnlineCarromBoard(
                        room = room,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        skinPalette = skinPalette,
                        gStrings = gStrings,
                        onSubmitMove = onSubmitMove
                    )
                    "BALL_POOL" -> OnlineBallPoolBoard(
                        room = room,
                        isHost = isHost,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        skinPalette = skinPalette,
                        gStrings = gStrings,
                        onSubmitMove = onSubmitMove
                    )
                    else -> OnlineActionDuelBoard(
                        room = room,
                        isMyTurn = isMyTurn,
                        localUid = localUid,
                        opponentUid = opponentUid,
                        gStrings = gStrings,
                        onSubmitMove = onSubmitMove
                    )
                }
            }

            else -> {
                Text(
                    text = if (gStrings.isBn) "রুম বাতিল করা হয়েছে।" else "Room was cancelled.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = royal.textPrimary
                )
                Button(onClick = onLeaveOrForfeit) {
                    Text(if (gStrings.isBn) "ফিরে যান" else "Return")
                }
            }
        }
    }
}

@Composable
fun TournamentSettlementBanner(
    receipt: TournamentSettlementReceipt,
    gStrings: GameUiStrings,
    modifier: Modifier = Modifier
) {
    val isFreeCoinBonus = receipt.entryFee <= 0.0
    val isCashback = !isFreeCoinBonus && receipt.outcome == GameMatchResult.LOSS
    val isWin = receipt.outcome == GameMatchResult.WIN
    val bg = when {
        isWin || isFreeCoinBonus -> listOf(Color(0xFF065F46), Color(0xFF059669))
        isCashback -> listOf(Color(0xFF141F35), Color(0xFF1E3A5F))
        else -> listOf(Color(0xFF334155), Color(0xFF475569))
    }
    val title = when {
        isFreeCoinBonus -> if (gStrings.isBn) "🪙 ম্যাচ রিওয়ার্ড কয়েন যোগ হয়েছে!" else "🪙 Match Game Coins Earned!"
        isWin -> gStrings.prizeWonTitle
        isCashback -> gStrings.cashbackReceivedTitle
        else -> gStrings.entryRefundedTitle
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
        modifier = modifier.fillMaxWidth().testTag("tournament_settlement_banner")
    ) {
        Column(
            modifier = Modifier
                .background(Brush.linearGradient(bg))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Text(
                text = "+${receipt.creditedAmount.toInt()} → ${receipt.creditedWalletBucket} WALLET",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFDE68A)
            )
        }
    }
}

// ---- Synced Interactive Online Boards ----

@Composable
private fun OnlineSholoGutiBoard(
    room: MultiplayerRoomDoc,
    isHost: Boolean,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    skinPalette: BoardSkinPalette,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val state = remember(room.statePayload) {
        OnlineMatchSerializer.decodeSholoGuti(room.statePayload) ?: SholoGutiEngine.newGame()
    }
    val myColor = if (isHost) SholoGutiPlayer.RUBY else SholoGutiPlayer.GOLD
    var selectedNode by remember(room.moveCount) { mutableStateOf<Int?>(state.chainedNodeId) }
    val legalMoves = remember(state) { SholoGutiEngine.allLegalMoves(state) }
    val legalMovesFromSelected = remember(selectedNode, legalMoves) {
        if (selectedNode == null) emptyMap()
        else legalMoves.filter { it.from == selectedNode }.associateBy { it.to }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = skinPalette.feltSurface,
        border = BorderStroke(1.5.dp, skinPalette.accentBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Ruby: ${state.rubyCount} (Cap ${state.rubyCaptured})", color = Color(0xFFFB7185), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("Gold: ${state.goldCount} (Cap ${state.goldCaptured})", color = Color(0xFFF5C451), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Text(state.statusLog, color = Color.White, style = MaterialTheme.typography.labelSmall)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .pointerInput(state, isMyTurn, selectedNode) {
                        detectTapGestures { offset ->
                            if (!isMyTurn || state.outcome != SholoGutiOutcome.ONGOING) return@detectTapGestures
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val tapped = SholoGutiEngine.NODES.minByOrNull { node ->
                                val nx = if (isHost) node.normX else (1f - node.normX)
                                val ny = if (isHost) node.normY else (1f - node.normY)
                                hypot(offset.x - nx * w, offset.y - ny * h)
                            } ?: return@detectTapGestures
                            val tx = (if (isHost) tapped.normX else 1f - tapped.normX) * w
                            val ty = (if (isHost) tapped.normY else 1f - tapped.normY) * h
                            if (hypot(offset.x - tx, offset.y - ty) > w * 0.12f) return@detectTapGestures

                            val move = legalMovesFromSelected[tapped.id]
                            if (move != null) {
                                GameSoundEngine.play(if (move.isCapture) GameSoundEffect.CAPTURE else GameSoundEffect.MOVE)
                                val next = SholoGutiEngine.applyMove(state, move)
                                val finished = next.outcome != SholoGutiOutcome.ONGOING
                                val nextTurnUid = when {
                                    finished -> localUid
                                    next.turn == SholoGutiPlayer.RUBY -> room.hostUid
                                    else -> room.guestUid
                                }
                                val winner = when (next.outcome) {
                                    SholoGutiOutcome.RUBY_WINS -> room.hostUid
                                    SholoGutiOutcome.GOLD_WINS -> room.guestUid
                                    SholoGutiOutcome.DRAW -> "DRAW"
                                    SholoGutiOutcome.ONGOING -> ""
                                }
                                selectedNode = next.chainedNodeId
                                onSubmitMove(
                                    room.roomCode,
                                    OnlineMatchSerializer.encodeSholoGuti(next),
                                    nextTurnUid,
                                    room.moveCount + 1,
                                    next.statusLog,
                                    winner,
                                    finished
                                )
                            } else if (state.chainedNodeId == null && state.board[tapped.id] == myColor && legalMoves.any { it.from == tapped.id }) {
                                selectedNode = tapped.id
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                fun pt(id: Int): Offset {
                    val n = SholoGutiEngine.NODES[id]
                    val x = (if (isHost) n.normX else 1f - n.normX) * w
                    val y = (if (isHost) n.normY else 1f - n.normY) * h
                    return Offset(x, y)
                }

                SholoGutiEngine.EDGES.forEach { (a, b) ->
                    drawLine(
                        color = skinPalette.accentBorder.copy(alpha = 0.5f),
                        start = pt(a),
                        end = pt(b),
                        strokeWidth = 3.5f,
                        cap = StrokeCap.Round
                    )
                }

                SholoGutiEngine.NODES.forEach { node ->
                    val center = pt(node.id)
                    val targetMove: SholoGutiMove? = legalMovesFromSelected[node.id]
                    drawCircle(color = skinPalette.boardDark, radius = 9f, center = center)
                    if (targetMove != null) {
                        drawCircle(
                            color = if (targetMove.isCapture) Color(0xFFEF4444) else Color(0xFF10B981),
                            radius = w * 0.042f,
                            center = center
                        )
                    }
                    val bead = state.board[node.id]
                    if (bead != null) {
                        val isSel = selectedNode == node.id
                        val fill = if (bead == SholoGutiPlayer.RUBY) Color(0xFFE11D48) else Color(0xFFF5C451)
                        if (isSel) {
                            drawCircle(color = Color.White, radius = w * 0.056f, center = center, style = Stroke(width = 4f))
                        }
                        drawCircle(color = fill, radius = w * 0.046f, center = center)
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineSnakesLaddersBoard(
    room: MultiplayerRoomDoc,
    isHost: Boolean,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    skinPalette: BoardSkinPalette,
    gStrings: GameUiStrings,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val syncedState = remember(room.statePayload) {
        OnlineMatchSerializer.decodeSnakes(
            room.statePayload,
            hostName = room.hostName,
            guestName = room.guestName.ifBlank { "Opponent" }
        ) ?: SnakesLaddersEngine.newGame(2, playVsBot = false)
    }
    var localState by remember(room.moveCount, room.statePayload) { mutableStateOf(syncedState) }
    val legalMoves = remember(localState) { SnakesLaddersEngine.legalMoves(localState) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = skinPalette.feltSurface,
        border = BorderStroke(1.5.dp, skinPalette.accentBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "👑 ${gStrings.gameTitle(ArenaGameId.SNAKES_LADDERS)} • Dice [${localState.dieA}] & [${localState.dieB}]",
                style = MaterialTheme.typography.titleSmall,
                color = Color(0xFFF5C76A),
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = localState.statusLog,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.9f)
            )
            localState.players.forEach { p ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.name, color = Color(p.color), fontWeight = FontWeight.ExtraBold)
                            Text(
                                text = "👑 ${p.crownedCount}/${SnakesLaddersEngine.CROWN_HEROES_TO_WIN} • ${p.crownPoints}/${SnakesLaddersEngine.CROWN_POINTS_TO_WIN} pts",
                                color = Color(0xFFF5C76A),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            p.heroes.forEach { h ->
                                Text(
                                    text = "H-${h.romanLabel}: ${if (h.isCrowned) "👑64" else "#${h.position}"}${if (h.isShielded) "🛡️" else ""}",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            if (isMyTurn && localState.phase != SnakesPhase.GAME_OVER) {
                if (localState.phase == SnakesPhase.WAIT_ROLL) {
                    Button(
                        onClick = {
                            GameSoundEngine.play(GameSoundEffect.DICE_TICK)
                            val rolled = SnakesLaddersEngine.rollDice(localState)
                            localState = rolled
                            // If no legal move existed, rollDice already advanced turn -> submit immediately
                            if (rolled.phase == SnakesPhase.WAIT_ROLL) {
                                val nextTurnUid = if (rolled.currentTurnIndex == 0) room.hostUid else room.guestUid
                                onSubmitMove(
                                    room.roomCode,
                                    OnlineMatchSerializer.encodeSnakes(rolled),
                                    nextTurnUid,
                                    room.moveCount + 1,
                                    rolled.statusLog,
                                    "",
                                    false
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5C76A), contentColor = Color(0xFF0B1220)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("🎲 ${if (gStrings.isBn) "ডুয়াল ডাইস রোল করুন" else "Roll Dual Tactical Dice"}", fontWeight = FontWeight.ExtraBold)
                    }
                } else if (localState.phase == SnakesPhase.CHOOSE_MOVE) {
                    Text(
                        text = if (gStrings.isBn) "কৌশলগত চাল বেছে নিন (হিরো + ডাইস):" else "Choose your Hero & Tactical Move:",
                        color = Color(0xFFFDE68A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        legalMoves.take(6).forEach { move ->
                            val hRoman = localState.currentPlayer.heroes.getOrNull(move.heroIndex)?.romanLabel ?: "I"
                            OutlinedButton(
                                onClick = {
                                    GameSoundEngine.play(GameSoundEffect.MOVE)
                                    val next = SnakesLaddersEngine.applyMove(localState, move)
                                    val finished = next.phase == SnakesPhase.GAME_OVER
                                    val nextTurnUid = when {
                                        finished -> localUid
                                        next.currentTurnIndex == 0 -> room.hostUid
                                        else -> room.guestUid
                                    }
                                    val winnerUid = when (next.winner?.id) {
                                        0 -> room.hostUid
                                        1 -> room.guestUid
                                        else -> ""
                                    }
                                    localState = next
                                    onSubmitMove(
                                        room.roomCode,
                                        OnlineMatchSerializer.encodeSnakes(next),
                                        nextTurnUid,
                                        room.moveCount + 1,
                                        next.statusLog,
                                        winnerUid,
                                        finished
                                    )
                                },
                                border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "${move.tag.emoji} Hero $hRoman • ${move.dieOption.label} (+${move.steps}) → Tile #${move.finalPos} [${move.tag.label}]",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineConnectFourBoard(
    room: MultiplayerRoomDoc,
    isHost: Boolean,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    skinPalette: BoardSkinPalette,
    gStrings: GameUiStrings,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val state = remember(room.statePayload) {
        OnlineMatchSerializer.decodeConnectFour(room.statePayload) ?: ConnectFourEngine.newGame()
    }
    val legalCols = remember(state) { ConnectFourEngine.legalColumns(state).toSet() }
    val myColorLabel = if (isHost) {
        if (gStrings.isBn) "সোলার গোল্ড" else "Solar Gold"
    } else {
        if (gStrings.isBn) "ক্রিমসন রুবি" else "Crimson Ruby"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF10203D),
        border = BorderStroke(1.5.dp, skinPalette.accentBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "👑 ${gStrings.gameTitle(ArenaGameId.CONNECT_FOUR)}",
                    color = Color(0xFFF5C76A),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
                Text(
                    text = myColorLabel,
                    color = if (isHost) Color(0xFFF5C76A) else Color(0xFFFB7185),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
            for (r in 0 until ConnectFourState.ROWS) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (c in 0 until ConnectFourState.COLS) {
                        val idx = r * ConnectFourState.COLS + c
                        val disc = state.board[idx]
                        val isWin = idx in state.winningCells
                        val canDrop = isMyTurn && state.outcome == ConnectFourOutcome.ONGOING && c in legalCols
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(
                                    when (disc) {
                                        ConnectFourDisc.SOLAR -> Color(0xFFF5C76A)
                                        ConnectFourDisc.CRIMSON -> Color(0xFFE11D48)
                                        ConnectFourDisc.EMPTY -> Color(0xFF0A1426)
                                    }
                                )
                                .border(
                                    width = if (isWin) 2.5.dp else 1.dp,
                                    color = if (isWin) Color.White else Color(0xFF28426B),
                                    shape = CircleShape
                                )
                                .clickable(enabled = canDrop) {
                                    val next = ConnectFourEngine.dropDisc(state, c)
                                    if (next.moveCount == state.moveCount) return@clickable
                                    GameSoundEngine.play(GameSoundEffect.MOVE)
                                    val finished = next.outcome != ConnectFourOutcome.ONGOING
                                    val winner = when (next.outcome) {
                                        ConnectFourOutcome.SOLAR_WINS -> room.hostUid
                                        ConnectFourOutcome.CRIMSON_WINS -> room.guestUid
                                        ConnectFourOutcome.DRAW -> "DRAW"
                                        ConnectFourOutcome.ONGOING -> ""
                                    }
                                    onSubmitMove(
                                        room.roomCode,
                                        OnlineMatchSerializer.encodeConnectFour(next),
                                        if (finished) localUid else opponentUid,
                                        room.moveCount + 1,
                                        "Dropped disc in column ${c + 1}",
                                        winner,
                                        finished
                                    )
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineCarromBoard(
    room: MultiplayerRoomDoc,
    isHost: Boolean,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    skinPalette: BoardSkinPalette,
    gStrings: GameUiStrings,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val syncedState = remember(room.statePayload) {
        OnlineMatchSerializer.decodeCarrom(room.statePayload)
            ?: CarromEngine.newGame(isVsBot = false, mode = CarromMode.CLASSIC)
    }
    var localState by remember(room.moveCount, room.statePayload) { mutableStateOf(syncedState) }
    var dragOrigin by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }
    var isSimulatingShot by remember(room.moveCount) { mutableStateOf(false) }

    LaunchedEffect(isSimulatingShot) {
        if (!isSimulatingShot) return@LaunchedEffect
        var current = localState
        var safetyTicks = 0
        while (current.phase == CarromPhase.MOVING && safetyTicks < 360) {
            current = CarromEngine.updatePhysics(current, dt = 0.016f)
            localState = current
            safetyTicks++
            delay(16L)
        }
        isSimulatingShot = false
        val finished = current.phase == CarromPhase.ROUND_OVER || current.winner != null
        val nextTurnUid = when {
            finished -> localUid
            current.turn == CarromTurn.PLAYER_1 -> room.hostUid
            else -> room.guestUid
        }
        val winnerUid = when (current.winner) {
            CarromTurn.PLAYER_1 -> room.hostUid
            CarromTurn.PLAYER_2 -> room.guestUid
            null -> ""
        }
        onSubmitMove(
            room.roomCode,
            OnlineMatchSerializer.encodeCarrom(current),
            nextTurnUid,
            room.moveCount + 1,
            current.statusMessage.ifBlank { "Shot #${current.shotNumber}" },
            winnerUid,
            finished
        )
    }

    val pullPowerPct = remember(dragOrigin, dragCurrent) {
        val o = dragOrigin
        val c = dragCurrent
        if (o == null || c == null) 0 else {
            val dist = hypot(o.x - c.x, o.y - c.y)
            ((dist * 0.0024f / CarromEngine.MAX_IMPULSE) * 100f).toInt().coerceIn(0, 100)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF2B1810),
        border = BorderStroke(1.5.dp, skinPalette.accentBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⚪ ${room.hostName.take(10)}: ${localState.player1Score}",
                    color = Color(0xFFFDF8EE),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
                Text(
                    text = if (pullPowerPct > 0) "POWER $pullPowerPct%" else localState.mode.title,
                    color = Color(0xFFF5C76A),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                Text(
                    text = "⚫ ${room.guestName.ifBlank { "Guest" }.take(10)}: ${localState.player2Score}",
                    color = Color(0xFFE2E8F0),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
            }
            Text(
                text = localState.statusMessage.ifBlank {
                    if (isMyTurn) "Slide striker & pull back to shoot!" else "Opponent is aiming..."
                },
                color = Color(0xFFCBD5E1),
                style = MaterialTheme.typography.labelSmall
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .pointerInput(isMyTurn, isSimulatingShot, room.moveCount) {
                        detectDragGestures(
                            onDragStart = { start ->
                                if (!isMyTurn || isSimulatingShot || localState.phase != CarromPhase.AIMING) return@detectDragGestures
                                dragOrigin = start
                                dragCurrent = start
                            },
                            onDrag = { change, _ ->
                                if (dragOrigin != null) {
                                    change.consume()
                                    dragCurrent = change.position
                                }
                            },
                            onDragCancel = {
                                dragOrigin = null
                                dragCurrent = null
                            },
                            onDragEnd = {
                                val o = dragOrigin
                                val c = dragCurrent
                                dragOrigin = null
                                dragCurrent = null
                                if (o != null && c != null && isMyTurn && !isSimulatingShot && localState.phase == CarromPhase.AIMING) {
                                    val flip = if (isHost) 1f else -1f
                                    val dx = (o.x - c.x) * 0.0024f * flip
                                    val dy = (o.y - c.y) * 0.0024f * flip
                                    if (sqrt(dx * dx + dy * dy) >= 0.03f) {
                                        GameSoundEngine.play(GameSoundEffect.MOVE)
                                        localState = CarromEngine.shootStriker(localState, dx, dy)
                                        isSimulatingShot = true
                                    }
                                }
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val cy = h / 2f
                val scale = w / 2f
                val flip = if (isHost) 1f else -1f

                fun toScreen(bx: Float, by: Float): Offset =
                    Offset(cx + bx * flip * scale, cy + by * flip * scale)

                // Board surface
                drawRect(color = Color(0xFFF3E2C3))
                drawRect(color = Color(0xFF4A2511), style = Stroke(width = w * 0.055f))
                drawCircle(
                    color = Color(0xFF991B1B).copy(alpha = 0.55f),
                    radius = scale * 0.22f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3f)
                )
                // Pockets
                CarromEngine.POCKETS.forEach { p ->
                    drawCircle(color = Color(0xFF111827), radius = p.radius * scale, center = toScreen(p.x, p.y))
                }
                // Pieces
                localState.pieces.forEach { piece ->
                    if (piece.isPocketed || piece.animScale <= 0.05f) return@forEach
                    val pos = toScreen(piece.x, piece.y)
                    val r = piece.radius * scale * piece.animScale
                    val fill = when (piece.type) {
                        CarromPieceType.WHITE -> Color(0xFFFFFBEB)
                        CarromPieceType.BLACK -> Color(0xFF1E293B)
                        CarromPieceType.QUEEN -> Color(0xFFDC2626)
                        CarromPieceType.STRIKER -> Color(0xFF38BDF8)
                    }
                    drawCircle(color = fill, radius = r, center = pos)
                    drawCircle(color = Color(0xFF0F172A).copy(alpha = 0.55f), radius = r, center = pos, style = Stroke(width = 2.5f))
                }
                // Aim laser line
                val o = dragOrigin
                val c = dragCurrent
                val striker = localState.pieces.firstOrNull { it.type == CarromPieceType.STRIKER }
                if (o != null && c != null && striker != null) {
                    val sPos = toScreen(striker.x, striker.y)
                    val aimDx = (o.x - c.x) * 1.4f
                    val aimDy = (o.y - c.y) * 1.4f
                    drawLine(
                        color = Color(0xFFEF4444),
                        start = sPos,
                        end = Offset(sPos.x + aimDx, sPos.y + aimDy),
                        strokeWidth = 5f,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
                    )
                }
            }

            if (isMyTurn && !isSimulatingShot && localState.phase == CarromPhase.AIMING) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (gStrings.isBn) "স্ট্রাইকার" else "Striker",
                        color = Color(0xFFF5C76A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Slider(
                        value = if (isHost) localState.strikerBaselineX else -localState.strikerBaselineX,
                        onValueChange = { v ->
                            val targetX = if (isHost) v else -v
                            localState = CarromEngine.setStrikerBaselineX(localState, targetX)
                        },
                        valueRange = -CarromEngine.BASELINE_MAX_X..CarromEngine.BASELINE_MAX_X,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF38BDF8),
                            activeTrackColor = Color(0xFFF5C76A)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineBallPoolBoard(
    room: MultiplayerRoomDoc,
    isHost: Boolean,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    skinPalette: BoardSkinPalette,
    gStrings: GameUiStrings,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val syncedState = remember(room.statePayload) {
        OnlineMatchSerializer.decodeBallPool(room.statePayload)
            ?: BallPoolEngine.newGame(isVsBot = false)
    }
    var localState by remember(room.moveCount, room.statePayload) { mutableStateOf(syncedState) }
    var aimAngleRad by remember(room.moveCount) { mutableFloatStateOf((-kotlin.math.PI / 2.0).toFloat()) }
    var shotPower by remember(room.moveCount) { mutableFloatStateOf(0.68f) }
    var isSimulatingShot by remember(room.moveCount) { mutableStateOf(false) }

    LaunchedEffect(isSimulatingShot) {
        if (!isSimulatingShot) return@LaunchedEffect
        var current = localState
        var safetyTicks = 0
        while (current.phase == PoolPhase.MOVING && safetyTicks < 600) {
            current = BallPoolEngine.updatePhysics(current, dt = 0.016f)
            localState = current
            safetyTicks++
            delay(16L)
        }
        isSimulatingShot = false
        val finished = current.phase == PoolPhase.GAME_OVER || current.winner != null
        val nextTurnUid = when {
            finished -> localUid
            current.turn == PoolTurn.PLAYER_1 -> room.hostUid
            else -> room.guestUid
        }
        val winnerUid = when (current.winner) {
            PoolTurn.PLAYER_1 -> room.hostUid
            PoolTurn.PLAYER_2 -> room.guestUid
            null -> ""
        }
        onSubmitMove(
            room.roomCode,
            OnlineMatchSerializer.encodeBallPool(current),
            nextTurnUid,
            room.moveCount + 1,
            current.statusMessage.ifBlank { "Pool Shot #${current.shotNumber}" },
            winnerUid,
            finished
        )
    }

    val aimGuide = remember(localState, aimAngleRad) {
        if (localState.phase == PoolPhase.AIMING && isMyTurn && !isSimulatingShot) {
            BallPoolEngine.computeAimGuide(localState, aimAngleRad)
        } else null
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF1F120A),
        border = BorderStroke(1.5.dp, skinPalette.accentBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🎱 ${room.hostName.take(9)} (${localState.player1Group.name.take(6)} ${localState.player1Pocketed}/7)",
                    color = Color(0xFFF5C76A),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp
                )
                Text(
                    text = "${room.guestName.ifBlank { "Guest" }.take(9)} (${localState.player2Pocketed}/7)",
                    color = Color(0xFF6EE7B7),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Text(
                text = when {
                    localState.phase == PoolPhase.BALL_IN_HAND && isMyTurn ->
                        if (gStrings.isBn) "বল-ইন-হ্যান্ড! টেবিলে ট্যাপ করে সাদা বল বসান" else "Ball-in-Hand! Tap the felt to place the cue ball"
                    else -> localState.statusMessage.ifBlank {
                        if (isMyTurn) "Drag on table to aim, set power & tap STRIKE!" else "Waiting for opponent's shot..."
                    }
                },
                color = Color(0xFFE2E8F0),
                style = MaterialTheme.typography.labelSmall
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.60f)
                    .clip(RoundedCornerShape(14.dp))
                    .pointerInput(isMyTurn, isSimulatingShot, localState.phase, room.moveCount) {
                        if (!isMyTurn || isSimulatingShot) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val rail = w * 0.06f
                            val feltW = (w - rail * 2f).coerceAtLeast(1f)
                            val feltH = (h - rail * 2f).coerceAtLeast(1f)
                            val scaleX = (feltW / 2f) / BallPoolEngine.TABLE_HALF_W
                            val scaleY = (feltH / 2f) / BallPoolEngine.TABLE_HALF_H

                            fun updateFromOffset(pt: Offset) {
                                val wx = (pt.x - w / 2f) / scaleX
                                val wy = (pt.y - h / 2f) / scaleY
                                if (localState.phase == PoolPhase.BALL_IN_HAND) {
                                    localState = BallPoolEngine.placeCueBall(localState, wx, wy)
                                } else if (localState.phase == PoolPhase.AIMING) {
                                    val cue = localState.balls.firstOrNull { it.isCue && !it.isPocketed } ?: return
                                    val dx = wx - cue.x
                                    val dy = wy - cue.y
                                    if (dx * dx + dy * dy > 0.002f) {
                                        aimAngleRad = kotlin.math.atan2(dy, dx)
                                    }
                                }
                            }

                            updateFromOffset(down.position)
                            drag(down.id) { change ->
                                change.consume()
                                updateFromOffset(change.position)
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val rail = w * 0.06f
                val feltW = w - rail * 2f
                val feltH = h - rail * 2f
                val scaleX = (feltW / 2f) / BallPoolEngine.TABLE_HALF_W
                val scaleY = (feltH / 2f) / BallPoolEngine.TABLE_HALF_H
                val ballScale = minOf(scaleX, scaleY)

                fun toScreen(wx: Float, wy: Float): Offset =
                    Offset(w / 2f + wx * scaleX, h / 2f + wy * scaleY)

                // Mahogany rail + Emerald felt
                drawRoundRect(color = Color(0xFF4A2511), cornerRadius = CornerRadius(24f, 24f))
                drawRoundRect(
                    color = Color(0xFF0B6B46),
                    topLeft = Offset(rail, rail),
                    size = Size(feltW, feltH),
                    cornerRadius = CornerRadius(14f, 14f)
                )
                // Pockets
                BallPoolEngine.POCKETS.forEach { p ->
                    drawCircle(color = Color(0xFF090D16), radius = p.radius * ballScale, center = toScreen(p.x, p.y))
                }
                // Raycasted Aim Guide
                if (aimGuide != null) {
                    val cuePos = toScreen(aimGuide.cueX, aimGuide.cueY)
                    val ghostPos = toScreen(aimGuide.ghostX, aimGuide.ghostY)
                    val guideColor = if (aimGuide.isLegalTarget) Color(0xFF34D399) else Color(0xFFF87171)
                    drawLine(
                        color = Color.White.copy(alpha = 0.85f),
                        start = cuePos,
                        end = ghostPos,
                        strokeWidth = 3.2f,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    )
                    drawCircle(
                        color = guideColor,
                        radius = BallPoolEngine.BALL_RADIUS * ballScale,
                        center = ghostPos,
                        style = Stroke(width = 2.4f)
                    )
                    if (aimGuide.targetLineEndX != null && aimGuide.targetLineEndY != null) {
                        val hitBall = aimGuide.hitBallNumber?.let { num ->
                            localState.balls.firstOrNull { it.number == num && !it.isPocketed }
                        }
                        val startPt = if (hitBall != null) toScreen(hitBall.x, hitBall.y) else ghostPos
                        drawLine(
                            color = guideColor,
                            start = startPt,
                            end = toScreen(aimGuide.targetLineEndX, aimGuide.targetLineEndY),
                            strokeWidth = 4f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                // Balls
                localState.balls.forEach { b ->
                    if (b.isPocketed || b.animScale <= 0.05f) return@forEach
                    val pos = toScreen(b.x, b.y)
                    val r = b.radius * ballScale * b.animScale
                    val baseColor = when (b.number) {
                        0 -> Color.White
                        8 -> Color(0xFF111827)
                        1, 9 -> Color(0xFFFACC15)
                        2, 10 -> Color(0xFF2563EB)
                        3, 11 -> Color(0xFFDC2626)
                        4, 12 -> Color(0xFF7C3AED)
                        5, 13 -> Color(0xFFF97316)
                        6, 14 -> Color(0xFF16A34A)
                        else -> Color(0xFF991B1B)
                    }
                    if (b.isStripe) {
                        drawCircle(color = Color.White, radius = r, center = pos)
                        drawCircle(color = baseColor, radius = r * 0.68f, center = pos)
                    } else {
                        drawCircle(color = baseColor, radius = r, center = pos)
                    }
                    drawCircle(color = Color.Black.copy(alpha = 0.4f), radius = r, center = pos, style = Stroke(width = 2f))
                }
            }

            if (isMyTurn && !isSimulatingShot && localState.phase == PoolPhase.AIMING) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${(shotPower * 100).toInt()}%",
                        color = Color(0xFFF5C76A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Slider(
                        value = shotPower,
                        onValueChange = { shotPower = it },
                        valueRange = 0.15f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFF5C76A),
                            activeTrackColor = Color(0xFF10B981)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            GameSoundEngine.play(GameSoundEffect.MOVE)
                            localState = BallPoolEngine.shootByAngleAndPower(localState, aimAngleRad, shotPower)
                            isSimulatingShot = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFF5C76A),
                            contentColor = Color(0xFF0A0F1D)
                        )
                    ) {
                        Text(if (gStrings.isBn) "শট" else "STRIKE", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineActionDuelBoard(
    room: MultiplayerRoomDoc,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    gStrings: GameUiStrings,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    val canSubmit = isMyTurn && room.status == "PLAYING"
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, royal.borderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "⚔️ ${room.gameType.replace("_", " ")} Online Challenge",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = royal.gold
            )
            Text(
                text = if (canSubmit) {
                    if (gStrings.isBn) "দুই প্লেয়ার লাইভ রুমে সংযুক্ত! আপনার পালা চলছে — ম্যাচ শেষে রেজাল্ট সাবমিট করুন অথবা প্রতিপক্ষকে পালা পাস করুন।"
                    else "Both players are connected! It is your turn to report the duel outcome or pass reporting turn to your opponent."
                } else {
                    if (gStrings.isBn) "প্রতিপক্ষের রেজাল্ট সাবমিটের জন্য অপেক্ষা করা হচ্ছে..."
                    else "Waiting for opponent's turn to submit or pass duel result..."
                },
                style = MaterialTheme.typography.bodySmall,
                color = royal.textSecondary,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    enabled = canSubmit,
                    onClick = {
                        onSubmitMove(room.roomCode, room.statePayload, localUid, room.moveCount + 1, "Victory Claimed", localUid, true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = royal.success, contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (gStrings.isBn) "জয় সাবমিট" else "Claim Win", fontWeight = FontWeight.ExtraBold)
                }
                OutlinedButton(
                    enabled = canSubmit,
                    onClick = {
                        onSubmitMove(room.roomCode, room.statePayload, opponentUid, room.moveCount + 1, "Draw", "DRAW", true)
                    },
                    border = BorderStroke(1.dp, royal.borderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.textPrimary),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (gStrings.isBn) "ড্র" else "Draw", fontWeight = FontWeight.Bold)
                }
            }
            if (canSubmit && opponentUid.isNotBlank()) {
                TextButton(
                    onClick = {
                        onSubmitMove(room.roomCode, room.statePayload, opponentUid, room.moveCount + 1, "Turn passed to opponent", "", false)
                    }
                ) {
                    Text(
                        text = if (gStrings.isBn) "প্রতিপক্ষকে সাবমিট করার পালা দিন" else "Pass Report Turn to Opponent",
                        color = royal.gold,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineChessBoard(
    room: MultiplayerRoomDoc,
    isHost: Boolean,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    skinPalette: BoardSkinPalette,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val state = remember(room.statePayload) {
        OnlineMatchSerializer.decodeChess(room.statePayload) ?: ChessGameState()
    }
    var selectedSquare by remember(room.moveCount) { mutableStateOf<Int?>(null) }
    val myColor = if (isHost) PieceColor.WHITE else PieceColor.BLACK
    val legalMoves = remember(state) { ChessEngine.legalMoves(state) }
    val targetsForSelected = remember(selectedSquare, legalMoves) {
        if (selectedSquare == null) emptyMap()
        else legalMoves.filter { it.from == selectedSquare }.associateBy { it.to }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, skinPalette.accentBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val rows = if (isHost) (0..7) else (7 downTo 0)
            val cols = if (isHost) (0..7) else (7 downTo 0)
            for (r in rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (c in cols) {
                        val sq = r * 8 + c
                        val piece = state.board[sq]
                        val isLight = (r + c) % 2 == 0
                        val isSelected = selectedSquare == sq
                        val targetMove = targetsForSelected[sq]
                        val bg = when {
                            isSelected -> skinPalette.accentBorder.copy(alpha = 0.7f)
                            targetMove != null -> Color(0xFF10B981).copy(alpha = 0.55f)
                            isLight -> skinPalette.boardLight
                            else -> skinPalette.boardDark
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(bg)
                                .clickable(enabled = isMyTurn && state.outcome == ChessOutcome.ONGOING) {
                                    if (targetMove != null) {
                                        val finalMove = if (targetMove.promotion != null) {
                                            targetMove.copy(promotion = com.example.domain.games.PieceType.QUEEN)
                                        } else targetMove
                                        GameSoundEngine.play(GameSoundEffect.MOVE)
                                        val next = ChessEngine.applyMove(state, finalMove)
                                        val finished = next.outcome != ChessOutcome.ONGOING
                                        val winner = when (next.outcome) {
                                            ChessOutcome.WHITE_WINS -> room.hostUid
                                            ChessOutcome.BLACK_WINS -> room.guestUid
                                            ChessOutcome.STALEMATE,
                                            ChessOutcome.DRAW_FIFTY_MOVE,
                                            ChessOutcome.DRAW_INSUFFICIENT_MATERIAL -> "DRAW"
                                            ChessOutcome.ONGOING -> ""
                                        }
                                        selectedSquare = null
                                        onSubmitMove(
                                            room.roomCode,
                                            OnlineMatchSerializer.encodeChess(next),
                                            if (finished) localUid else opponentUid,
                                            room.moveCount + 1,
                                            "Moved ${piece?.symbol() ?: "piece"}",
                                            winner,
                                            finished
                                        )
                                    } else if (piece != null && piece.color == myColor) {
                                        selectedSquare = sq
                                    } else {
                                        selectedSquare = null
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (piece != null) {
                                Text(
                                    text = piece.symbol(),
                                    fontSize = 24.sp,
                                    color = if (piece.color == PieceColor.WHITE) Color(0xFF111827) else Color(0xFF000000),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineLudoControlBoard(
    room: MultiplayerRoomDoc,
    isHost: Boolean,
    isMyTurn: Boolean,
    localUid: String,
    opponentUid: String,
    skinPalette: BoardSkinPalette,
    gStrings: GameUiStrings,
    onSubmitMove: (String, String, String, Int, String, String, Boolean) -> Unit
) {
    val state = remember(room.statePayload) {
        OnlineMatchSerializer.decodeLudo(room.statePayload) ?: LudoEngine.newGame(2, playVsBot = false)
    }
    val myColor = if (isHost) LudoColor.RED else LudoColor.YELLOW
    val movable = remember(state) { LudoEngine.legalTokenIndices(state) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = skinPalette.feltSurface,
        border = BorderStroke(1.5.dp, skinPalette.accentBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "🎲 Dice: ${state.diceValue} • ${state.statusLog}",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )

            listOf(LudoColor.RED to room.hostName, LudoColor.YELLOW to room.guestName).forEach { (col, name) ->
                val list = state.tokens[col].orEmpty()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(name.ifBlank { col.displayName }, color = Color(col.colorHex), fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            list.forEach { tok ->
                                val canMove = isMyTurn && state.phase == LudoPhase.WAIT_MOVE && col == myColor && tok.index in movable
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (canMove) skinPalette.accentBorder else Color(col.colorHex).copy(alpha = 0.35f),
                                    modifier = Modifier.clickable(enabled = canMove) {
                                        GameSoundEngine.play(GameSoundEffect.MOVE)
                                        val next = LudoEngine.applyMove(state, tok.index)
                                        val finished = next.phase == LudoPhase.GAME_OVER
                                        val nextTurnUid = when {
                                            finished -> localUid
                                            next.currentTurn == LudoColor.RED -> room.hostUid
                                            else -> room.guestUid
                                        }
                                        val winner = when (next.winner) {
                                            LudoColor.RED -> room.hostUid
                                            LudoColor.YELLOW -> room.guestUid
                                            else -> ""
                                        }
                                        onSubmitMove(
                                            room.roomCode,
                                            OnlineMatchSerializer.encodeLudo(next),
                                            nextTurnUid,
                                            room.moveCount + 1,
                                            next.statusLog,
                                            winner,
                                            finished
                                        )
                                    }
                                ) {
                                    Text(
                                        text = when {
                                            tok.progress < 0 -> "Y"
                                            tok.progress >= 56 -> "👑"
                                            else -> "${tok.progress}"
                                        },
                                        color = if (canMove) Color.Black else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (isMyTurn && state.phase == LudoPhase.WAIT_ROLL) {
                Button(
                    onClick = {
                        GameSoundEngine.play(GameSoundEffect.DICE_TICK)
                        val rolled = Random.nextInt(1, 7)
                        val next = LudoEngine.applyRoll(state, rolled)
                        val nextTurnUid = if (next.currentTurn == LudoColor.RED) room.hostUid else room.guestUid
                        onSubmitMove(
                            room.roomCode,
                            OnlineMatchSerializer.encodeLudo(next),
                            nextTurnUid,
                            room.moveCount + 1,
                            "Rolled $rolled",
                            "",
                            false
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("🎲 ${gStrings.rollDice}", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
