package com.example.ui.screens.games

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.games.CloudTournamentDoc
import com.example.data.games.CloudTournamentEntryDoc
import com.example.data.games.CloudWalletLedgerDoc
import com.example.data.games.CloudWalletSummaryDoc
import com.example.data.games.FirestoreMultiplayerRepository
import com.example.data.games.MultiplayerRoomDoc
import com.example.data.games.RoomEmojiReactionDoc
import com.example.data.games.TournamentHubItem
import com.example.security.SecurityAuditReport
import com.example.ui.components.DeviceRestrictedBanner
import com.example.data.games.TournamentLeaderboardEntry
import com.example.data.games.TournamentSettlementReceipt
import com.example.data.local.BroadcastNotificationEntity
import com.example.data.local.ExternalTournamentEntity
import com.example.data.local.ExternalTournamentEntryEntity
import com.example.data.local.GameBotConfigEntity
import com.example.data.local.GameLeaderboardEntity
import com.example.data.local.GameMatchResult
import com.example.data.local.PlayWalletEntity
import com.example.data.local.PlayWalletLedgerEntity
import com.example.data.local.PlayWalletRequestEntity
import com.example.data.local.TournamentTierConfigEntity
import com.example.data.local.WalletPaymentChannel
import com.example.data.local.winRatePercent
import com.example.domain.games.BoardSkinPalette
import com.example.domain.games.GameSoundEffect
import com.example.domain.games.GameSoundEngine
import com.example.domain.games.PlayArmoryCatalog
import com.example.domain.games.PlayPaymentConfig
import com.example.i18n.LanguageManager
import com.example.i18n.LocalStrings
import com.example.payment.piprapay.PipraPayDepositUiState
import com.example.payment.piprapay.PipraPayGlobalConfig
import com.example.ui.components.RoyalSearchBar
import com.example.ui.components.RoyalThemeQuickToggleButton
import com.example.ui.payment.PipraPayCheckoutOverlay
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.LocalMidnightRoyalColors
import com.example.ui.theme.MidnightRoyalColors
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.MatchmakingScanState
import com.example.ui.viewmodel.OnlineAuthProfile
import kotlin.math.roundToInt

private enum class AllGamesCategory { ALL, BOARD, STRATEGY, ACTION }

private fun gameCategoryOf(game: ArenaGameId): AllGamesCategory = when (game) {
    ArenaGameId.LUDO, ArenaGameId.SNAKES_LADDERS, ArenaGameId.CARROM, ArenaGameId.BALL_POOL -> AllGamesCategory.BOARD
    ArenaGameId.SHOLO_GUTI, ArenaGameId.CHESS, ArenaGameId.CONNECT_FOUR -> AllGamesCategory.STRATEGY
    ArenaGameId.WAR_LAND, ArenaGameId.FRUIT_SLASH, ArenaGameId.STRIKE_ARENA, ArenaGameId.CAR_RACING, ArenaGameId.BADMINTON -> AllGamesCategory.ACTION
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesArenaScreen(
    leaderboard: List<GameLeaderboardEntity> = emptyList(),
    playWallet: PlayWalletEntity = PlayWalletEntity(ownerUserId = 0L),
    walletRequests: List<PlayWalletRequestEntity> = emptyList(),
    walletLedger: List<PlayWalletLedgerEntity> = emptyList(),
    cloudWalletSummary: CloudWalletSummaryDoc? = null,
    cloudWalletLedger: List<CloudWalletLedgerDoc> = emptyList(),
    paymentConfig: PlayPaymentConfig = PlayPaymentConfig(),
    tournamentTiers: List<TournamentTierConfigEntity> = emptyList(),
    gameBotConfigs: Map<String, GameBotConfigEntity> = emptyMap(),
    externalTournaments: List<ExternalTournamentEntity> = emptyList(),
    cloudTournaments: List<CloudTournamentDoc> = emptyList(),
    myExternalEntries: List<ExternalTournamentEntryEntity> = emptyList(),
    allExternalEntries: List<ExternalTournamentEntryEntity> = emptyList(),
    joinedCloudEntries: Map<String, CloudTournamentEntryDoc> = emptyMap(),
    inspectedCloudRoster: List<CloudTournamentEntryDoc> = emptyList(),
    tournamentLeaderboard: List<TournamentLeaderboardEntry> = emptyList(),
    currentUserId: Long = 0L,
    broadcastNotifications: List<BroadcastNotificationEntity> = emptyList(),
    liveSeatStatuses: Map<String, FirestoreMultiplayerRepository.LiveGameSeatStatus> = emptyMap(),
    matchmakingScanState: MatchmakingScanState = MatchmakingScanState.Idle,
    onlineAuth: OnlineAuthProfile? = null,
    activeOnlineRoom: MultiplayerRoomDoc? = null,
    activeRoomEmojiReactions: List<RoomEmojiReactionDoc> = emptyList(),
    recentOnlineRooms: List<MultiplayerRoomDoc> = emptyList(),
    selectedEntryFee: Double = 0.0,
    lastSettlement: TournamentSettlementReceipt? = null,
    playFeedbackMessage: String? = null,
    isOnlineBusy: Boolean = false,
    onClearPlayFeedback: () -> Unit = {},
    onClearSettlement: () -> Unit = {},
    onClearScanState: () -> Unit = {},
    onRefreshLiveSeats: () -> Unit = {},
    onSelectTournamentFee: (Double) -> Unit = {},
    onEnterTournamentMatch: (gameId: String, entryFee: Double, onEntered: () -> Unit) -> Unit = { _, _, cb -> cb() },
    onStartSmartMatchmaking: (gameId: String, tier: TournamentTierConfigEntity, onBotFallbackLaunch: (Int, Double, Double) -> Unit) -> Unit = { _, tier, cb -> cb(65, tier.entryFee, tier.winPrize) },
    onSettleTournamentMatch: (gameId: String, entryFee: Double, outcome: GameMatchResult, explicitWinPrize: Double?, isVsBot: Boolean) -> Unit = { _, _, _, _, _ -> },
    onJoinExternalTournament: (Long, String, String, () -> Unit) -> Unit = { _, _, _, _ -> },
    onJoinHubTournament: (TournamentHubItem, String, String, () -> Unit) -> Unit = { _, _, _, _ -> },
    onInspectTournamentRoster: (String?) -> Unit = {},
    onTriggerPreMatchAlert: (ExternalTournamentEntity) -> Unit = {},
    onSubmitDeposit: (WalletPaymentChannel, Double, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    pipraPayConfig: PipraPayGlobalConfig = PipraPayGlobalConfig(),
    pipraPayUiState: PipraPayDepositUiState = PipraPayDepositUiState(),
    defaultPayerName: String = "",
    defaultPayerContact: String = "",
    onStartPipraPayDeposit: (Double, String, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    onPipraPayRedirectSuccess: (String?) -> Unit = {},
    onPipraPayCheckoutCancelled: () -> Unit = {},
    onVerifyPipraPayPayment: (String) -> Unit = {},
    onDismissPipraPayOverlay: () -> Unit = {},
    onDiscardPendingPipraPay: () -> Unit = {},
    onSubmitWithdraw: (WalletPaymentChannel, Double, String, () -> Unit) -> Unit = { _, _, _, _ -> },
    onTransferTournamentToGame: (Double, () -> Unit) -> Unit = { _, _ -> },
    onPruneWalletHistory: () -> Unit = {},
    onBuyArmoryItem: (String) -> Unit = {},
    onEquipArmoryItem: (String) -> Unit = {},
    onConsumeSkill: (String, () -> Unit) -> Unit = { _, _ -> },
    onConsumeVoiceSeconds: (Int) -> Unit = {},
    onSendOnlineEmoji: (String) -> Unit = {},
    onSignInGoogleForOnline: () -> Unit = {},
    onSignOutOnline: () -> Unit = {},
    onCreateOnlineRoom: (String, Boolean, Double) -> Unit = { _, _, _ -> },
    onJoinOnlineRoom: (String) -> Unit = {},
    onQuickMatchOnline: (String, Double) -> Unit = { _, _ -> },
    onReopenOnlineRoom: (String) -> Unit = {},
    onSubmitOnlineMove: (String, String, String, Int, String, String, Boolean) -> Unit = { _, _, _, _, _, _, _ -> },
    onLeaveOnlineRoom: () -> Unit = {},
    onRecordMatch: (gameId: String, outcome: GameMatchResult, score: Int, vsBot: Boolean, botAccuracy: Int) -> Unit = { _, _, _, _, _ -> },
    onAwardMatchCoins: (gameId: String, outcome: GameMatchResult, isOnlineOrFriend: Boolean) -> Unit = { _, _, _ -> },
    onRecordLeaderboardPoints: (gameId: String, outcome: GameMatchResult, score: Int) -> Unit = { _, _, _ -> },
    onResetLeaderboard: () -> Unit = {},
    customPlayerName: String = "",
    onUseNameChangeCard: (String) -> Unit = {},
    onSaveCarHp: (Int) -> Unit = {},
    onRepairCarWithCoins: ((Boolean, String) -> Unit) -> Unit = { _ -> },
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    securityAudit: SecurityAuditReport? = null,
    onShowSecurityDetails: () -> Unit = {},
    onBack: () -> Unit
) {
    val isDeviceRestricted = securityAudit?.restrictCriticalOperations == true
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        GameSoundEngine.init(context)
        onRefreshLiveSeats()
    }

    val strings = LocalStrings.current
    val gStrings by LanguageManager.gameStrings.collectAsStateWithLifecycle()
    val financeColors = LocalFinanceColors.current
    val royal = LocalMidnightRoyalColors.current
    val soundEnabled by GameSoundEngine.soundEnabled.collectAsStateWithLifecycle()

    var selectedHubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Arena, 1 = Live Hub, 2 = Wallets, 3 = Armory
    var selectedGameCategoryName by rememberSaveable { mutableStateOf(AllGamesCategory.ALL.name) }
    val selectedGameCategory = remember(selectedGameCategoryName) {
        runCatching { AllGamesCategory.valueOf(selectedGameCategoryName) }.getOrDefault(AllGamesCategory.ALL)
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeGame by rememberSaveable { mutableStateOf<ArenaGameId?>(null) }
    var activeMatchFee by rememberSaveable { mutableDoubleStateOf(0.0) }
    var activeMatchWinPrize by rememberSaveable { mutableDoubleStateOf(0.0) }
    var activeMatchVsBot by rememberSaveable { mutableStateOf(true) }
    var activeMatchBotAccuracy by rememberSaveable { mutableIntStateOf(75) }
    var tierPickerGame by remember { mutableStateOf<ArenaGameId?>(null) }
    var previewRulesGame by remember { mutableStateOf<ArenaGameId?>(null) }
    var showLeaderboardSheet by remember { mutableStateOf(false) }
    var showTransactionHistoryScreen by rememberSaveable { mutableStateOf(false) }
    var activeSkillTip by remember { mutableStateOf<String?>(null) }
    // Badminton: tournament hub pre-filter and the scoring format chosen for the next online room
    var hubCategoryFilter by remember { mutableStateOf("ALL") }
    var badmintonOnlineFormat by remember { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(playFeedbackMessage) {
        playFeedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            onClearPlayFeedback()
        }
    }

    val leaderboardById = remember(leaderboard) { leaderboard.associateBy { it.gameId } }
    val skinPalette = remember(playWallet.equippedBoardSkinId) {
        PlayArmoryCatalog.boardSkinPalette(playWallet.equippedBoardSkinId)
    }
    val avatarGlyph = remember(playWallet.equippedAvatarId) {
        PlayArmoryCatalog.avatarGlyph(playWallet.equippedAvatarId)
    }
    val skillCharges = remember(playWallet.skillChargesJson) {
        PlayArmoryCatalog.parseSkillCharges(playWallet.skillChargesJson)
    }
    val nameChangeCardCharges = remember(skillCharges) {
        skillCharges[PlayArmoryCatalog.CARD_NAME_CHANGE] ?: 0
    }
    val effectivePlayerName = remember(customPlayerName, onlineAuth?.displayName) {
        customPlayerName.trim().takeIf { it.isNotBlank() }
            ?: onlineAuth?.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: "Player"
    }
    var showHubNameChangeDialog by remember { mutableStateOf(false) }
    val voiceSecondsRemaining = remember(playWallet.skillChargesJson) {
        PlayArmoryCatalog.voiceSecondsRemaining(playWallet)
    }
    val equippedVoicePack = remember(playWallet.skillChargesJson) {
        PlayArmoryCatalog.equippedVoicePack(playWallet)
    }

    if (showHubNameChangeDialog) {
        UniversalNameChangeDialog(
            currentName = effectivePlayerName,
            cardCharges = nameChangeCardCharges,
            isBn = gStrings.isBn,
            onDismiss = { showHubNameChangeDialog = false },
            onConfirmChangeName = { newName ->
                onUseNameChangeCard(newName)
            },
            onGoToGameShop = {
                selectedHubTab = 3
            }
        )
    }

    BackHandler {
        when {
            showTransactionHistoryScreen -> showTransactionHistoryScreen = false
            activeOnlineRoom != null -> onLeaveOnlineRoom()
            activeGame != null -> {
                activeGame = null
                activeMatchFee = 0.0
                activeSkillTip = null
                onClearSettlement()
            }
            else -> onBack()
        }
    }

    previewRulesGame?.let { g ->
        GameRulesModalSheet(gameId = g, onDismiss = { previewRulesGame = null })
    }

    if (showLeaderboardSheet) {
        GameLeaderboardModalSheet(
            entries = leaderboard,
            onResetLeaderboard = onResetLeaderboard,
            onDismiss = { showLeaderboardSheet = false }
        )
    }

    tierPickerGame?.let { g ->
        GameLobbyModalSheet(
            game = g,
            gStrings = gStrings,
            tournamentTiers = tournamentTiers,
            userWalletBalance = playWallet.tournamentBalance + playWallet.winningBalance,
            seatStatus = liveSeatStatuses[g.name],
            onDismiss = { tierPickerGame = null },
            onLaunchGame = { mode, botAcc, fee, prize, roomCode ->
                tierPickerGame = null
                if (isDeviceRestricted) {
                    onShowSecurityDetails()
                } else {
                    val configuredBotAcc = gameBotConfigs[g.name]?.botAccuracyPercent ?: botAcc
                    when (mode) {
                        GameLaunchMode.OFFLINE -> {
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                            activeMatchVsBot = false
                            activeMatchBotAccuracy = botAcc
                            activeSkillTip = null
                            activeGame = g
                        }
                        GameLaunchMode.BOT -> {
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                            activeMatchVsBot = true
                            activeMatchBotAccuracy = botAcc
                            activeSkillTip = null
                            activeGame = g
                        }
                        GameLaunchMode.FRIENDS_HOST -> {
                            if (onlineAuth == null) {
                                onSignInGoogleForOnline()
                            } else {
                                // Private friend room (publicRoom = false so random quick-match players don't hijack it!)
                                onCreateOnlineRoom(g.name, false, selectedEntryFee)
                            }
                        }
                        GameLaunchMode.FRIENDS_JOIN -> {
                            if (onlineAuth == null) {
                                onSignInGoogleForOnline()
                            } else if (!roomCode.isNullOrBlank()) {
                                onJoinOnlineRoom(roomCode.filter(Char::isLetterOrDigit).uppercase())
                            }
                        }
                        GameLaunchMode.ONLINE_MULTIPLAYER -> {
                            if (onlineAuth == null) {
                                onSignInGoogleForOnline()
                            } else {
                                onQuickMatchOnline(g.name, selectedEntryFee)
                            }
                        }
                        GameLaunchMode.TOURNAMENT -> {
                            onEnterTournamentMatch(g.name, fee) {
                                activeMatchFee = fee
                                activeMatchWinPrize = prize
                                activeMatchVsBot = true
                                activeMatchBotAccuracy = configuredBotAcc
                                activeSkillTip = null
                                activeGame = g
                            }
                        }
                    }
                }
            }
        )
    }

    MatchmakingScanDialog(
        scanState = matchmakingScanState,
        isBn = gStrings.isBn,
        onlineAuth = onlineAuth,
        avatarGlyph = avatarGlyph,
        onCancel = onClearScanState
    )

    // Fullscreen Edge-to-Edge bypass for action titles (War Land, Fruit Slash, Strike Arena, and Apex Fury 3D)
    val fullscreenGame = activeGame
    if (
        activeOnlineRoom == null &&
        (fullscreenGame == ArenaGameId.WAR_LAND ||
            fullscreenGame == ArenaGameId.FRUIT_SLASH ||
            fullscreenGame == ArenaGameId.STRIKE_ARENA ||
            fullscreenGame == ArenaGameId.CAR_RACING ||
            fullscreenGame == ArenaGameId.BADMINTON)
    ) {
        val settleWebGl: (GameMatchResult, Int, Boolean, Int) -> Unit = { outcome, score, vsBot, acc ->
            onRecordMatch(fullscreenGame.name, outcome, score, vsBot, acc)
            if (activeMatchFee > 0.0) {
                val feeToSettle = activeMatchFee
                val prizeToSettle = activeMatchWinPrize.takeIf { it > 0.0 }
                activeMatchFee = 0.0
                activeMatchWinPrize = 0.0
                onSettleTournamentMatch(fullscreenGame.name, feeToSettle, outcome, prizeToSettle, vsBot)
            } else {
                onAwardMatchCoins(fullscreenGame.name, outcome, false)
                onRecordLeaderboardPoints(fullscreenGame.name, outcome, score)
            }
        }
        val ownedItems = remember(playWallet.ownedItemsCsv) { PlayArmoryCatalog.ownedItemSet(playWallet) }
        val equippedCharSkin = remember(ownedItems) {
            PlayArmoryCatalog.items
                .firstOrNull { it.category == com.example.domain.games.ArmoryItemCategory.WAR_CHARACTER && it.id in ownedItems }
                ?.id ?: "war_char_commando"
        }
        val equippedGunSkin = remember(ownedItems) {
            PlayArmoryCatalog.items
                .firstOrNull { it.category == com.example.domain.games.ArmoryItemCategory.WAR_WEAPON_SKIN && it.id in ownedItems }
                ?.id ?: "war_gun_dragon_ak"
        }
        val equippedCarBody = remember(playWallet.ownedItemsCsv, playWallet.skillChargesJson) {
            PlayArmoryCatalog.equippedCarBodyId(playWallet)
        }
        val equippedCarGun = remember(playWallet.ownedItemsCsv, playWallet.skillChargesJson) {
            PlayArmoryCatalog.equippedCarGunId(playWallet)
        }
        val equippedCarLauncher = remember(playWallet.ownedItemsCsv, playWallet.skillChargesJson) {
            PlayArmoryCatalog.equippedCarLauncherId(playWallet)
        }
        val currentCarHp = remember(playWallet.skillChargesJson) {
            PlayArmoryCatalog.carHpPercent(playWallet)
        }
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14))) {
            when (fullscreenGame) {
                ArenaGameId.WAR_LAND -> {
                    WarLandScreen(
                        playerDisplayName = effectivePlayerName,
                        equippedCharSkin = equippedCharSkin,
                        equippedGunSkin = equippedGunSkin,
                        mode = if (activeMatchFee > 0.0) "TOURNAMENT" else if (activeMatchVsBot) "BOT" else "CLASSIC",
                        voiceSecondsRemaining = voiceSecondsRemaining,
                        equippedVoicePackLabel = equippedVoicePack?.voiceShortLabel.orEmpty(),
                        equippedVoicePackGlyph = equippedVoicePack?.iconGlyph.orEmpty(),
                        onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                        onRecordMatch = settleWebGl,
                        onExit = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                        }
                    )
                }
                ArenaGameId.STRIKE_ARENA -> {
                    StrikeArenaScreen(
                        soundOn = soundEnabled,
                        isBengali = gStrings.isBn,
                        customPlayerName = effectivePlayerName,
                        nameChangeCardCharges = nameChangeCardCharges,
                        onUseNameChangeCard = onUseNameChangeCard,
                        onOpenArmoryShop = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                            selectedHubTab = 3
                        },
                        activeOnlineRoom = null,
                        onOpenOnlineLobby = {
                            activeGame = null
                            tierPickerGame = ArenaGameId.STRIKE_ARENA
                        },
                        onOpenTournamentLobby = {
                            activeGame = null
                            selectedHubTab = 1
                        },
                        onAwardCoins = { _, _ ->
                            settleWebGl(GameMatchResult.WIN, 500, activeMatchVsBot, activeMatchBotAccuracy)
                        },
                        onBackToHub = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                        }
                    )
                }
                ArenaGameId.CAR_RACING -> {
                    CarRacingScreen(
                        soundOn = soundEnabled,
                        isBengali = gStrings.isBn,
                        customPlayerName = effectivePlayerName,
                        nameChangeCardCharges = nameChangeCardCharges,
                        carBodyId = equippedCarBody,
                        carGunId = equippedCarGun,
                        carLauncherId = equippedCarLauncher,
                        carHpPercent = currentCarHp,
                        gameCoins = playWallet.gameBalance,
                        initialBotAccuracy = activeMatchBotAccuracy,
                        isTournamentMode = activeMatchFee > 0.0,
                        activeOnlineRoom = null,
                        onUseNameChangeCard = onUseNameChangeCard,
                        onOpenArmoryShop = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                            selectedHubTab = 3
                        },
                        onOpenOnlineLobby = {
                            activeGame = null
                            tierPickerGame = ArenaGameId.CAR_RACING
                        },
                        onOpenTournamentLobby = {
                            activeGame = null
                            selectedHubTab = 1
                        },
                        onSaveCarHp = onSaveCarHp,
                        onRepairCarWithCoins = onRepairCarWithCoins,
                        onRecordMatch = settleWebGl,
                        onBackToHub = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                        }
                    )
                }
                ArenaGameId.BADMINTON -> {
                    BadmintonScreen(
                        soundOn = soundEnabled,
                        isBengali = gStrings.isBn,
                        playerName = effectivePlayerName,
                        localUid = onlineAuth?.uid ?: currentUserId.toString(),
                        gameCoins = playWallet.gameBalance,
                        launchMode = when {
                            activeMatchFee > 0.0 -> "TOURNAMENT"
                            activeMatchVsBot -> "BOT"
                            else -> "LOBBY"
                        },
                        botAccuracy = activeMatchBotAccuracy,
                        entryFee = activeMatchFee,
                        voiceSecondsRemaining = voiceSecondsRemaining,
                        equippedVoicePackLabel = equippedVoicePack?.voiceShortLabel.orEmpty(),
                        equippedVoicePackGlyph = equippedVoicePack?.iconGlyph.orEmpty(),
                        nameChangeCardCharges = nameChangeCardCharges,
                        onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                        onUseNameChangeCard = onUseNameChangeCard,
                        onQuickMatch = { type, format ->
                            badmintonOnlineFormat = format
                            if (onlineAuth == null) onSignInGoogleForOnline() else onQuickMatchOnline(type, selectedEntryFee)
                        },
                        onCreatePrivateRoom = { type, format ->
                            badmintonOnlineFormat = format
                            if (onlineAuth == null) onSignInGoogleForOnline() else onCreateOnlineRoom(type, false, 0.0)
                        },
                        onJoinRoom = { code ->
                            if (onlineAuth == null) onSignInGoogleForOnline() else onJoinOnlineRoom(code)
                        },
                        onOpenTournamentHub = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                            hubCategoryFilter = "BADMINTON"
                            selectedHubTab = 1
                        },
                        onOpenTierLobby = {
                            activeGame = null
                            tierPickerGame = ArenaGameId.BADMINTON
                        },
                        onOpenLeaderboard = { showLeaderboardSheet = true },
                        onOpenVoiceShop = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                            selectedHubTab = 3
                        },
                        onRecordMatch = settleWebGl,
                        onExit = {
                            activeGame = null
                            activeMatchFee = 0.0
                            activeMatchWinPrize = 0.0
                        }
                    )
                }
                else -> {
                    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                        UniversalGameCommsStrip(
                            gameId = fullscreenGame.name,
                            matchId = "local_${fullscreenGame.name}_${currentUserId}",
                            isOnlineMatch = false,
                            localUid = onlineAuth?.uid,
                            localDisplayName = effectivePlayerName,
                            voiceSecondsRemaining = voiceSecondsRemaining,
                            equippedVoicePackName = equippedVoicePack?.voiceShortLabel,
                            equippedVoicePackGlyph = equippedVoicePack?.iconGlyph,
                            nameChangeCardCharges = nameChangeCardCharges,
                            onlineEmojiReactions = emptyList(),
                            isBn = gStrings.isBn,
                            onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                            onSendOnlineEmoji = {},
                            onUseNameChangeCard = onUseNameChangeCard,
                            onOpenVoiceShop = {
                                activeGame = null
                                activeMatchFee = 0.0
                                activeMatchWinPrize = 0.0
                                selectedHubTab = 3
                            }
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            FruitSlashScreen(
                                mode = if (activeMatchVsBot) "bot" else "classic",
                                botAccuracy = activeMatchBotAccuracy,
                                onRecordMatch = settleWebGl,
                                onExit = {
                                    activeGame = null
                                    activeMatchFee = 0.0
                                    activeMatchWinPrize = 0.0
                                }
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // Online FynPlay Badminton Pro rooms (1v1 & 2v2) run fullscreen with event-based sync
    val badmintonRoom = activeOnlineRoom
    if (badmintonRoom != null && onlineAuth != null && BadmintonRoomTypes.isBadminton(badmintonRoom.gameType)) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF050B18))) {
            BadmintonScreen(
                soundOn = soundEnabled,
                isBengali = gStrings.isBn,
                playerName = effectivePlayerName,
                localUid = onlineAuth.uid,
                gameCoins = playWallet.gameBalance,
                launchMode = "ONLINE",
                entryFee = 0.0,
                preferredFormat = badmintonOnlineFormat,
                activeOnlineRoom = badmintonRoom,
                onlineEmojiReactions = activeRoomEmojiReactions,
                voiceSecondsRemaining = voiceSecondsRemaining,
                equippedVoicePackLabel = equippedVoicePack?.voiceShortLabel.orEmpty(),
                equippedVoicePackGlyph = equippedVoicePack?.iconGlyph.orEmpty(),
                nameChangeCardCharges = nameChangeCardCharges,
                onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                onUseNameChangeCard = onUseNameChangeCard,
                onLeaveOnlineRoom = onLeaveOnlineRoom,
                onOpenLeaderboard = { showLeaderboardSheet = true },
                onOpenVoiceShop = {
                    onLeaveOnlineRoom()
                    selectedHubTab = 3
                },
                onSubmitOnlineMove = onSubmitOnlineMove,
                onSendOnlineEmoji = onSendOnlineEmoji,
                onRecordMatch = { outcome, score, _, _ ->
                    // Only verified results reach this callback (see BadmintonScreen)
                    onRecordMatch("BADMINTON", outcome, score, false, 100)
                    if (badmintonRoom.entryFee > 0.0) {
                        onSettleTournamentMatch("BADMINTON", badmintonRoom.entryFee, outcome, null, false)
                    } else {
                        onAwardMatchCoins("BADMINTON", outcome, true)
                        onRecordLeaderboardPoints("BADMINTON", outcome, score)
                    }
                },
                onExit = onLeaveOnlineRoom
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(royal.bgMain)
            .safeDrawingPadding(),
        containerColor = royal.bgMain,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = royal.bgSecondary,
                    titleContentColor = royal.textPrimary,
                    navigationIconContentColor = royal.gold,
                    actionIconContentColor = royal.gold
                ),
                title = {
                    Column {
                        Text(
                            text = when {
                                activeOnlineRoom != null -> "${activeOnlineRoom.gameType} • #${activeOnlineRoom.roomCode}"
                                activeGame != null -> gStrings.gameTitle(activeGame!!)
                                else -> strings.gamesArenaTitle
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = royal.textPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = when {
                                activeOnlineRoom != null -> gStrings.onlineFriendsTitle
                                activeGame != null -> gStrings.gameSubtitle(activeGame!!)
                                else -> gStrings.arenaHeaderSubtitle
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = royal.textSecondary,
                            maxLines = 1
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            GameSoundEngine.play(GameSoundEffect.TAP)
                            when {
                                activeOnlineRoom != null -> onLeaveOnlineRoom()
                                activeGame != null -> {
                                    activeGame = null
                                    activeMatchFee = 0.0
                                    activeSkillTip = null
                                    onClearSettlement()
                                }
                                else -> onBack()
                            }
                        },
                        modifier = Modifier.testTag("games_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                    }
                },
                actions = {
                    // Live Chat Telegram @jim151 button
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF0284C7).copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = 0.5f)),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                GameSoundEngine.play(GameSoundEffect.TAP)
                                openTelegramSupportChat(context)
                            }
                            .testTag("games_topbar_live_chat_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = gStrings.liveChatLabel,
                                tint = Color(0xFF0284C7),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = gStrings.liveChatLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0284C7)
                            )
                        }
                    }

                    // Instant zero-restart Bangla <-> English toggle via LanguageManager singleton
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                GameSoundEngine.play(GameSoundEffect.TAP)
                                LanguageManager.toggleLanguage()
                            }
                            .testTag("games_language_toggle_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                Icons.Default.Translate,
                                contentDescription = gStrings.liveLanguageBadge,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = gStrings.liveLanguageBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Quick Midnight Royal / Royal Cloud Theme Toggle
                    RoyalThemeQuickToggleButton(
                        currentMode = themeMode,
                        onSelectMode = {
                            GameSoundEngine.play(GameSoundEffect.TAP)
                            onThemeModeChange(it)
                        }
                    )

                    IconButton(
                        onClick = {
                            GameSoundEngine.play(GameSoundEffect.TAP)
                            showLeaderboardSheet = true
                        },
                        modifier = Modifier.testTag("games_topbar_leaderboard_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.EmojiEvents,
                            contentDescription = gStrings.leaderboardTitle,
                            tint = royal.gold
                        )
                    }

                    IconButton(
                        onClick = { GameSoundEngine.toggleSound(context) },
                        modifier = Modifier.testTag("games_topbar_sound_btn")
                    ) {
                        Icon(
                            imageVector = if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = if (soundEnabled) gStrings.soundOn else gStrings.soundOff,
                            tint = if (soundEnabled) royal.primary else royal.textMuted
                        )
                    }
                }
            )
        }
    ) { pad ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
            contentAlignment = Alignment.TopCenter
        ) {
            // 1. Live Online Multiplayer Room view (with Universal Voice Chat + Live Real-Time Emoji Chat)
            if (activeOnlineRoom != null && onlineAuth != null) {
                if (activeOnlineRoom.gameType == "WAR_LAND") {
                    val ownedItems = remember(playWallet.ownedItemsCsv) { PlayArmoryCatalog.ownedItemSet(playWallet) }
                    val equippedCharSkin = remember(ownedItems) {
                        PlayArmoryCatalog.items
                            .firstOrNull { it.category == com.example.domain.games.ArmoryItemCategory.WAR_CHARACTER && it.id in ownedItems }
                            ?.id ?: "war_char_commando"
                    }
                    val equippedGunSkin = remember(ownedItems) {
                        PlayArmoryCatalog.items
                            .firstOrNull { it.category == com.example.domain.games.ArmoryItemCategory.WAR_WEAPON_SKIN && it.id in ownedItems }
                            ?.id ?: "war_gun_dragon_ak"
                    }
                    WarLandScreen(
                        playerDisplayName = effectivePlayerName,
                        equippedCharSkin = equippedCharSkin,
                        equippedGunSkin = equippedGunSkin,
                        mode = if (activeOnlineRoom.entryFee > 0.0) "TOURNAMENT" else "ONLINE",
                        voiceSecondsRemaining = voiceSecondsRemaining,
                        equippedVoicePackLabel = equippedVoicePack?.voiceShortLabel.orEmpty(),
                        equippedVoicePackGlyph = equippedVoicePack?.iconGlyph.orEmpty(),
                        nameChangeCardCharges = nameChangeCardCharges,
                        isBengali = gStrings.isBn,
                        onlineRoomCode = activeOnlineRoom.roomCode,
                        localUid = onlineAuth.uid,
                        onlineEmojiReactions = activeRoomEmojiReactions,
                        onSendOnlineEmoji = onSendOnlineEmoji,
                        onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                        onUseNameChangeCard = onUseNameChangeCard,
                        onOpenArmoryShop = {
                            onLeaveOnlineRoom()
                            selectedHubTab = 3
                        },
                        onRecordMatch = { outcome, score, _, _ ->
                            onRecordMatch("WAR_LAND", outcome, score, false, 100)
                            if (activeOnlineRoom.entryFee > 0.0) {
                                onSettleTournamentMatch("WAR_LAND", activeOnlineRoom.entryFee, outcome, null, false)
                            } else {
                                onAwardMatchCoins("WAR_LAND", outcome, true)
                                onRecordLeaderboardPoints("WAR_LAND", outcome, score)
                            }
                        },
                        onExit = onLeaveOnlineRoom
                    )
                    return@Box
                }
                if (activeOnlineRoom.gameType == "STRIKE_ARENA") {
                    StrikeArenaScreen(
                        soundOn = soundEnabled,
                        isBengali = gStrings.isBn,
                        customPlayerName = effectivePlayerName,
                        nameChangeCardCharges = nameChangeCardCharges,
                        onUseNameChangeCard = onUseNameChangeCard,
                        onOpenArmoryShop = {
                            onLeaveOnlineRoom()
                            selectedHubTab = 3
                        },
                        activeOnlineRoom = activeOnlineRoom,
                        onLeaveOnlineRoom = onLeaveOnlineRoom,
                        onAwardCoins = { _, _ ->
                            onRecordMatch("STRIKE_ARENA", GameMatchResult.WIN, 600, false, 100)
                            if (activeOnlineRoom.entryFee > 0.0) {
                                onSettleTournamentMatch("STRIKE_ARENA", activeOnlineRoom.entryFee, GameMatchResult.WIN, null, false)
                            } else {
                                onAwardMatchCoins("STRIKE_ARENA", GameMatchResult.WIN, true)
                                onRecordLeaderboardPoints("STRIKE_ARENA", GameMatchResult.WIN, 600)
                            }
                        },
                        onBackToHub = onLeaveOnlineRoom
                    )
                    return@Box
                }
                if (activeOnlineRoom.gameType == "CAR_RACING") {
                    val eqCarBody = remember(playWallet.ownedItemsCsv, playWallet.skillChargesJson) {
                        PlayArmoryCatalog.equippedCarBodyId(playWallet)
                    }
                    val eqCarGun = remember(playWallet.ownedItemsCsv, playWallet.skillChargesJson) {
                        PlayArmoryCatalog.equippedCarGunId(playWallet)
                    }
                    val eqCarLauncher = remember(playWallet.ownedItemsCsv, playWallet.skillChargesJson) {
                        PlayArmoryCatalog.equippedCarLauncherId(playWallet)
                    }
                    val curCarHp = remember(playWallet.skillChargesJson) {
                        PlayArmoryCatalog.carHpPercent(playWallet)
                    }
                    val ownedArmory = remember(playWallet.ownedItemsCsv) {
                        PlayArmoryCatalog.ownedItemSet(playWallet)
                    }
                    CarRacingScreen(
                        soundOn = soundEnabled,
                        isBengali = gStrings.isBn,
                        customPlayerName = effectivePlayerName,
                        nameChangeCardCharges = nameChangeCardCharges,
                        carBodyId = eqCarBody,
                        carGunId = eqCarGun,
                        carLauncherId = eqCarLauncher,
                        carHpPercent = curCarHp,
                        gameCoins = playWallet.gameBalance,
                        ownedArmoryIds = ownedArmory,
                        activeOnlineRoom = activeOnlineRoom,
                        onUseNameChangeCard = onUseNameChangeCard,
                        onBuyArmoryItem = onBuyArmoryItem,
                        onEquipArmoryItem = onEquipArmoryItem,
                        onOpenArmoryShop = {
                            onLeaveOnlineRoom()
                            selectedHubTab = 3
                        },
                        onSaveCarHp = onSaveCarHp,
                        onRepairCarWithCoins = onRepairCarWithCoins,
                        onRecordMatch = { outcome, score, _, _ ->
                            onRecordMatch("CAR_RACING", outcome, score, false, 100)
                            if (activeOnlineRoom.entryFee > 0.0) {
                                onSettleTournamentMatch("CAR_RACING", activeOnlineRoom.entryFee, outcome, null, false)
                            } else {
                                onAwardMatchCoins("CAR_RACING", outcome, true)
                                onRecordLeaderboardPoints("CAR_RACING", outcome, score)
                            }
                        },
                        onBackToHub = onLeaveOnlineRoom
                    )
                    return@Box
                }
                Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                    UniversalGameCommsStrip(
                        gameId = activeOnlineRoom.gameType,
                        matchId = activeOnlineRoom.roomCode,
                        isOnlineMatch = true,
                        localUid = onlineAuth.uid,
                        localDisplayName = effectivePlayerName,
                        voiceSecondsRemaining = voiceSecondsRemaining,
                        equippedVoicePackName = equippedVoicePack?.voiceShortLabel,
                        equippedVoicePackGlyph = equippedVoicePack?.iconGlyph,
                        nameChangeCardCharges = nameChangeCardCharges,
                        onlineEmojiReactions = activeRoomEmojiReactions,
                        isBn = gStrings.isBn,
                        onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                        onSendOnlineEmoji = onSendOnlineEmoji,
                        onUseNameChangeCard = onUseNameChangeCard,
                        onOpenVoiceShop = {
                            onLeaveOnlineRoom()
                            selectedHubTab = 3
                        }
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        OnlineRoomLiveScreen(
                            room = activeOnlineRoom,
                            localUid = onlineAuth.uid,
                            skinPalette = skinPalette,
                            settlementReceipt = lastSettlement,
                            gStrings = gStrings,
                            onSubmitMove = onSubmitOnlineMove,
                            onMatchFinished = { gId, fee, outcome ->
                                val score = when (outcome) {
                                    GameMatchResult.WIN -> 180
                                    GameMatchResult.DRAW -> 80
                                    GameMatchResult.LOSS -> 35
                                }
                                onRecordMatch(gId, outcome, score, false, 100)
                                if (fee > 0.0) {
                                    onSettleTournamentMatch(gId, fee, outcome, null, false)
                                } else {
                                    onAwardMatchCoins(gId, outcome, true)
                                    onRecordLeaderboardPoints(gId, outcome, score)
                                }
                            },
                            onLeaveOrForfeit = onLeaveOnlineRoom
                        )
                    }
                }
                return@Box
            }

            // 2. Hub Tabs or Active Offline/Tournament Game with crisp smooth transitions
            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                val cardColumnCount = if (maxWidth >= 560.dp) 3 else 2
                AnimatedContent(
                    targetState = activeGame,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(200)) + scaleIn(
                            initialScale = 0.96f,
                            animationSpec = tween(220)
                        )) togetherWith (fadeOut(animationSpec = tween(150)) + scaleOut(
                            targetScale = 0.98f,
                            animationSpec = tween(150)
                        ))
                    },
                    label = "games_arena_content",
                    modifier = Modifier.fillMaxSize()
                ) { current ->
                    when (current) {
                        null -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(royal.bgMain)
                            ) {
                                // Midnight Royal / Royal Cloud Tab Bar
                                TabRow(
                                    selectedTabIndex = selectedHubTab,
                                    containerColor = royal.bgSecondary,
                                    contentColor = royal.primary,
                                    indicator = { tabPositions ->
                                        if (selectedHubTab < tabPositions.size) {
                                            TabRowDefaults.SecondaryIndicator(
                                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedHubTab]),
                                                height = 3.dp,
                                                color = royal.gold
                                            )
                                        }
                                    }
                                ) {
                                    Tab(
                                        selected = selectedHubTab == 0,
                                        onClick = { selectedHubTab = 0 },
                                        selectedContentColor = royal.primary,
                                        unselectedContentColor = royal.textMuted,
                                        text = { Text(gStrings.tabArena, maxLines = 1, fontWeight = if (selectedHubTab == 0) FontWeight.ExtraBold else FontWeight.Medium) },
                                        icon = { Icon(Icons.Default.SportsEsports, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        modifier = Modifier.testTag("play_tab_arena")
                                    )
                                    Tab(
                                        selected = selectedHubTab == 1,
                                        onClick = { selectedHubTab = 1 },
                                        selectedContentColor = royal.primary,
                                        unselectedContentColor = royal.textMuted,
                                        text = { Text(if (gStrings.isBn) "ফ্রি ফায়ার" else "Free Fire", maxLines = 1, fontWeight = if (selectedHubTab == 1) FontWeight.ExtraBold else FontWeight.Medium) },
                                        icon = { Icon(Icons.Default.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        modifier = Modifier.testTag("play_tab_esports")
                                    )
                                    Tab(
                                        selected = selectedHubTab == 2,
                                        onClick = { selectedHubTab = 2 },
                                        selectedContentColor = royal.primary,
                                        unselectedContentColor = royal.textMuted,
                                        text = { Text(gStrings.tabWallets, maxLines = 1, fontWeight = if (selectedHubTab == 2) FontWeight.ExtraBold else FontWeight.Medium) },
                                        icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        modifier = Modifier.testTag("play_tab_wallets")
                                    )
                                    Tab(
                                        selected = selectedHubTab == 3,
                                        onClick = { selectedHubTab = 3 },
                                        selectedContentColor = royal.primary,
                                        unselectedContentColor = royal.textMuted,
                                        text = { Text(gStrings.tabArmory, maxLines = 1, fontWeight = if (selectedHubTab == 3) FontWeight.ExtraBold else FontWeight.Medium) },
                                        icon = { Icon(Icons.Default.ShoppingBag, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                        modifier = Modifier.testTag("play_tab_armory")
                                    )
                                }

                                val filteredArenaGames = remember(selectedGameCategory, searchQuery, gStrings.isBn) {
                                    val byCategory = if (selectedGameCategory == AllGamesCategory.ALL) ArenaGameId.entries
                                    else ArenaGameId.entries.filter { gameCategoryOf(it) == selectedGameCategory }
                                    val q = searchQuery.trim().lowercase()
                                    if (q.isEmpty()) byCategory
                                    else byCategory.filter { g ->
                                        gStrings.gameTitle(g).lowercase().contains(q) ||
                                            gStrings.gameSubtitle(g).lowercase().contains(q) ||
                                            gStrings.gameBadge(g).lowercase().contains(q) ||
                                            g.name.lowercase().contains(q)
                                    }
                                }

                                when (selectedHubTab) {
                                    0 -> LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        broadcastNotifications.firstOrNull()?.let { latestBroadcast ->
                                            item(key = "latest_admin_broadcast") {
                                                LatestBroadcastBanner(broadcast = latestBroadcast)
                                            }
                                        }

                                        // ---- MIDNIGHT ROYAL VIP ARENA HERO ----
                                        item(key = "arena_hero") {
                                            val totalGames = ArenaGameId.entries.size
                                            Surface(
                                                shape = RoundedCornerShape(22.dp),
                                                color = Color.Transparent,
                                                border = BorderStroke(
                                                    width = 1.5.dp,
                                                    brush = Brush.linearGradient(
                                                        listOf(royal.gold, royal.primary, royal.goldDeep)
                                                    )
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .shadow(if (royal.isDark) 8.dp else 4.dp, RoundedCornerShape(22.dp))
                                                    .clip(RoundedCornerShape(22.dp))
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(
                                                            Brush.linearGradient(
                                                                listOf(royal.heroStart, royal.heroEnd)
                                                            )
                                                        )
                                                        .padding(18.dp)
                                                ) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Surface(
                                                                shape = RoundedCornerShape(50),
                                                                color = Color(0xFFF5C76A).copy(alpha = 0.2f),
                                                                border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.7f))
                                                            ) {
                                                                Text(
                                                                    text = if (gStrings.isBn) "✦ মিডনাইট রয়্যাল এরিনা" else "✦ MIDNIGHT ROYAL ARENA",
                                                                    color = Color(0xFFF5C76A),
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Black,
                                                                    letterSpacing = 0.8.sp,
                                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                                )
                                                            }
                                                            Surface(
                                                                shape = RoundedCornerShape(50),
                                                                color = Color(0xFF22C58B).copy(alpha = 0.2f),
                                                                border = BorderStroke(1.dp, Color(0xFF22C58B).copy(alpha = 0.6f))
                                                            ) {
                                                                Text(
                                                                    text = if (gStrings.isBn) "🟢 ${totalGames}টি প্রো গেম লাইভ" else "🟢 $totalGames PRO GAMES LIVE",
                                                                    color = Color(0xFFA7F3D0),
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.ExtraBold,
                                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                                )
                                                            }
                                                        }

                                                        Text(
                                                            text = "$avatarGlyph ${gStrings.arenaBannerTitle}",
                                                            style = MaterialTheme.typography.titleLarge.copy(
                                                                fontWeight = FontWeight.ExtraBold
                                                            ),
                                                            color = Color(0xFFF8FAFC)
                                                        )
                                                        Text(
                                                            text = gStrings.arenaBannerDesc,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = Color(0xFFD7E9FF)
                                                        )

                                                        // Clean User-Friendly Player Profile & Universal Name Change Row
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(top = 4.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Surface(
                                                                shape = RoundedCornerShape(50),
                                                                color = Color(0xFF0F172A).copy(alpha = 0.72f),
                                                                border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.65f)),
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(50))
                                                                    .clickable {
                                                                        GameSoundEngine.play(GameSoundEffect.TAP)
                                                                        showHubNameChangeDialog = true
                                                                    }
                                                                    .testTag("arena_hero_name_change_btn")
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "🏷️ $effectivePlayerName",
                                                                        color = Color.White,
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.ExtraBold
                                                                    )
                                                                    Surface(
                                                                        shape = RoundedCornerShape(50),
                                                                        color = if (nameChangeCardCharges > 0) Color(0xFF22C58B) else Color(0xFFF5C76A)
                                                                    ) {
                                                                        Text(
                                                                            text = if (nameChangeCardCharges > 0) {
                                                                                if (gStrings.isBn) "নাম পরিবর্তন (${nameChangeCardCharges})" else "Change Name ($nameChangeCardCharges)"
                                                                            } else {
                                                                                if (gStrings.isBn) "✏️ নাম পরিবর্তন" else "✏️ Change Name"
                                                                            },
                                                                            color = Color(0xFF0B1220),
                                                                            fontSize = 10.sp,
                                                                            fontWeight = FontWeight.Black,
                                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        item(key = "dual_wallet_strip") {
                                            if (securityAudit != null && isDeviceRestricted) {
                                                DeviceRestrictedBanner(
                                                    report = securityAudit,
                                                    onShowDetails = onShowSecurityDetails,
                                                    modifier = Modifier.padding(bottom = 10.dp)
                                                )
                                            }
                                            DualWalletCompactStrip(
                                                wallet = playWallet,
                                                gStrings = gStrings,
                                                onOpenWalletsTab = { selectedHubTab = 2 }
                                            )
                                        }

                                        // Play & Earn Entry Fee Quick Strip (Midnight Royal / Royal Cloud)
                                        item(key = "tournament_tier_selector") {
                                            Surface(
                                                shape = RoundedCornerShape(18.dp),
                                                color = royal.surfaceCard,
                                                border = BorderStroke(1.dp, royal.borderDefault),
                                                shadowElevation = if (royal.isDark) 0.dp else 1.5.dp,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = if (gStrings.isBn) "🏆 Play & Earn এন্ট্রি ফি স্লট" else "🏆 Play & Earn Entry Slots",
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = royal.gold
                                                        )
                                                        Text(
                                                            text = if (gStrings.isBn) "১০০% ক্যাশব্যাক" else "100% Cashback",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = royal.success
                                                        )
                                                    }
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        PlayArmoryCatalog.TOURNAMENT_ENTRY_TIERS.forEach { tier ->
                                                            val selected = selectedEntryFee == tier
                                                            FilterChip(
                                                                selected = selected,
                                                                onClick = {
                                                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                                                    onSelectTournamentFee(tier)
                                                                },
                                                                colors = FilterChipDefaults.filterChipColors(
                                                                    containerColor = royal.surfaceElevated,
                                                                    labelColor = royal.textPrimary,
                                                                    selectedContainerColor = royal.gold,
                                                                    selectedLabelColor = if (royal.isDark) Color(0xFF141005) else Color.White
                                                                ),
                                                                border = FilterChipDefaults.filterChipBorder(
                                                                    enabled = true,
                                                                    selected = selected,
                                                                    borderColor = royal.borderDefault,
                                                                    selectedBorderColor = royal.gold
                                                                ),
                                                                label = {
                                                                    Text(
                                                                        text = if (tier == 0.0) gStrings.freePlayLabel else "৳${tier.toInt()}",
                                                                        fontWeight = FontWeight.ExtraBold
                                                                    )
                                                                },
                                                                modifier = Modifier.testTag("tournament_fee_chip_${tier.toInt()}")
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = gStrings.lossCashbackBanner,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = royal.textSecondary,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }

                                        // Online Multiplayer & Friends Card
                                        item(key = "online_multiplayer_lobby") {
                                            OnlineMultiplayerLobbyCard(
                                                onlineAuth = onlineAuth,
                                                avatarGlyph = avatarGlyph,
                                                selectedEntryFee = selectedEntryFee,
                                                recentRooms = recentOnlineRooms,
                                                isBusy = isOnlineBusy,
                                                gStrings = gStrings,
                                                onSignInGoogle = onSignInGoogleForOnline,
                                                onSignOutOnline = onSignOutOnline,
                                                onCreatePrivateRoom = { game ->
                                                    onCreateOnlineRoom(game.name, false, selectedEntryFee)
                                                },
                                                onQuickMatch = { game ->
                                                    onQuickMatchOnline(game.name, selectedEntryFee)
                                                },
                                                onJoinByCode = onJoinOnlineRoom,
                                                onReopenRoom = onReopenOnlineRoom
                                            )
                                        }

                                        item(key = "arena_leaderboard_overview") {
                                            GameLeaderboardOverviewCard(
                                                entries = leaderboard,
                                                onOpenFullSheet = { showLeaderboardSheet = true }
                                            )
                                        }

                                        // ---- FEATURED SPOTLIGHT CAROUSEL (TOP 4 FLAGSHIP GAMES) ----
                                        if (selectedGameCategory == AllGamesCategory.ALL && searchQuery.isBlank()) {
                                            item(key = "featured_spotlight_carousel") {
                                                val featuredGames = remember {
                                                    listOf(
                                                        ArenaGameId.BADMINTON,
                                                        ArenaGameId.WAR_LAND,
                                                        ArenaGameId.CAR_RACING,
                                                        ArenaGameId.STRIKE_ARENA,
                                                        ArenaGameId.LUDO
                                                    )
                                                }
                                                Column(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Icon(
                                                                Icons.Default.AutoAwesome,
                                                                contentDescription = null,
                                                                tint = royal.gold,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                            Text(
                                                                text = if (gStrings.isBn) "🔥 হট ও ফিচার্ড গেমস" else "🔥 FEATURED ARENA",
                                                                style = MaterialTheme.typography.titleSmall.copy(
                                                                    fontWeight = FontWeight.ExtraBold
                                                                ),
                                                                color = royal.textPrimary
                                                            )
                                                        }
                                                        Text(
                                                            text = if (gStrings.isBn) "ট্যাপ করেই খেলুন" else "Swipe & Play",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = royal.gold,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }

                                                    LazyRow(
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                        contentPadding = PaddingValues(horizontal = 2.dp)
                                                    ) {
                                                        items(featuredGames, key = { "feat_${it.name}" }) { game ->
                                                            FeaturedSpotlightGameCard(
                                                                game = game,
                                                                seatStatus = liveSeatStatuses[game.name],
                                                                gStrings = gStrings,
                                                                onPlay = {
                                                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                                                    if (isDeviceRestricted) {
                                                                        onShowSecurityDetails()
                                                                    } else if (game == ArenaGameId.BADMINTON) {
                                                                        // Badminton has its own full lobby (modes, career, practice, online)
                                                                        activeMatchFee = 0.0
                                                                        activeMatchWinPrize = 0.0
                                                                        activeMatchVsBot = false
                                                                        activeGame = game
                                                                    } else {
                                                                        onRefreshLiveSeats()
                                                                        tierPickerGame = game
                                                                    }
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // ---- ALL GAMES SECTION HEADER + SEARCH + CATEGORY PILLS ----
                                        item(key = "all_games_premium_header") {
                                            val totalCount = ArenaGameId.entries.size
                                            Surface(
                                                shape = RoundedCornerShape(20.dp),
                                                color = royal.surfaceCard,
                                                border = BorderStroke(
                                                    width = 1.dp,
                                                    brush = Brush.linearGradient(
                                                        listOf(royal.gold.copy(alpha = 0.4f), royal.borderDefault)
                                                    )
                                                ),
                                                shadowElevation = if (royal.isDark) 2.dp else 1.5.dp,
                                                modifier = Modifier.fillMaxWidth()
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
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = if (gStrings.isBn) "✦ গেম কার্ড গ্যালারি (ALL GAMES)" else "✦ GAME CARD ARENA",
                                                                style = MaterialTheme.typography.titleMedium.copy(
                                                                    fontWeight = FontWeight.ExtraBold
                                                                ),
                                                                color = royal.textPrimary
                                                            )
                                                            Text(
                                                                text = if (gStrings.isBn) "যেকোনো গেম কার্ডে ট্যাপ করলেই Play & Earn স্লট ওপেন হবে"
                                                                else "Tap any game card to launch Play & Earn or Free Modes",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = royal.textSecondary
                                                            )
                                                        }
                                                        Surface(
                                                            shape = RoundedCornerShape(50),
                                                            color = royal.goldSoft,
                                                            border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.55f))
                                                        ) {
                                                            Text(
                                                                text = "${filteredArenaGames.size}/$totalCount",
                                                                color = royal.gold,
                                                                fontWeight = FontWeight.Black,
                                                                fontSize = 11.sp,
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                            )
                                                        }
                                                    }

                                                    RoyalSearchBar(
                                                        query = searchQuery,
                                                        onQueryChange = { searchQuery = it },
                                                        placeholder = if (gStrings.isBn) "গেম খুঁজুন (ক্রাউন, ওয়ার ল্যান্ড, লুডু, দাবা...)" else "Search games (Crown, War Land, Ludo, Chess...)",
                                                        testTag = "arena_game_search_bar"
                                                    )

                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        listOf(
                                                            AllGamesCategory.ALL to (if (gStrings.isBn) "সব ($totalCount)" else "All ($totalCount)"),
                                                            AllGamesCategory.BOARD to (if (gStrings.isBn) "বোর্ড গেম" else "Board"),
                                                            AllGamesCategory.STRATEGY to (if (gStrings.isBn) "স্ট্র্যাটেজি" else "Strategy"),
                                                            AllGamesCategory.ACTION to (if (gStrings.isBn) "আর্কেড ও অ্যাকশন" else "Action & Arcade")
                                                        ).forEach { (cat, label) ->
                                                            val selected = selectedGameCategory == cat
                                                            FilterChip(
                                                                selected = selected,
                                                                onClick = {
                                                                    GameSoundEngine.play(GameSoundEffect.TAP)
                                                                    selectedGameCategoryName = cat.name
                                                                },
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
                                                                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                                                },
                                                                modifier = Modifier.testTag("all_games_filter_${cat.name.lowercase()}")
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        if (filteredArenaGames.isEmpty()) {
                                            item(key = "arena_empty_search") {
                                                Surface(
                                                    shape = RoundedCornerShape(20.dp),
                                                    color = royal.surfaceCard,
                                                    border = BorderStroke(1.dp, royal.borderDefault),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(24.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.SportsEsports,
                                                            contentDescription = null,
                                                            tint = royal.gold,
                                                            modifier = Modifier.size(36.dp)
                                                        )
                                                        Text(
                                                            text = if (gStrings.isBn) "কোনো গেম খুঁজে পাওয়া যায়নি" else "No matching games found",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = royal.textPrimary
                                                        )
                                                        OutlinedButton(
                                                            onClick = {
                                                                searchQuery = ""
                                                                selectedGameCategoryName = AllGamesCategory.ALL.name
                                                            },
                                                            border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.6f))
                                                        ) {
                                                            Text(
                                                                text = if (gStrings.isBn) "সব গেম দেখুন" else "Show All Games",
                                                                color = royal.gold,
                                                                fontWeight = FontWeight.Bold
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        } else {
                                            val gameRows = filteredArenaGames.chunked(cardColumnCount)
                                            itemsIndexed(
                                                items = gameRows,
                                                key = { _, row -> row.joinToString("_") { it.name } }
                                            ) { _, rowGames ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    rowGames.forEach { game ->
                                                        val seatStatus = liveSeatStatuses[game.name]
                                                        ArenaGameMenuCard(
                                                            game = game,
                                                            stats = leaderboardById[game.name],
                                                            selectedEntryFee = selectedEntryFee,
                                                            seatStatus = seatStatus,
                                                            gStrings = gStrings,
                                                            onPlay = {
                                                                GameSoundEngine.play(GameSoundEffect.TAP)
                                                                if (isDeviceRestricted) {
                                                                    onShowSecurityDetails()
                                                                } else if (game == ArenaGameId.BADMINTON) {
                                                                    activeMatchFee = 0.0
                                                                    activeMatchWinPrize = 0.0
                                                                    activeMatchVsBot = false
                                                                    activeGame = game
                                                                } else {
                                                                    onRefreshLiveSeats()
                                                                    tierPickerGame = game
                                                                }
                                                            },
                                                            onRules = {
                                                                GameSoundEngine.play(GameSoundEffect.TAP)
                                                                previewRulesGame = game
                                                            },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    repeat((cardColumnCount - rowGames.size).coerceAtLeast(0)) {
                                                        Spacer(Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }

                                        item { Spacer(Modifier.height(24.dp)) }
                                    }

                                    1 -> TournamentHubView(
                                        initialCategory = hubCategoryFilter,
                                        cloudTournaments = cloudTournaments,
                                        localTournaments = externalTournaments,
                                        myLocalEntries = myExternalEntries,
                                        allLocalEntries = allExternalEntries,
                                        joinedCloudEntries = joinedCloudEntries,
                                        inspectedCloudRoster = inspectedCloudRoster,
                                        tournamentLeaderboard = tournamentLeaderboard,
                                        onlineAuth = onlineAuth,
                                        currentUserId = currentUserId,
                                        wallet = playWallet,
                                        isBn = gStrings.isBn,
                                        onSignInGoogle = onSignInGoogleForOnline,
                                        onInspectRoster = onInspectTournamentRoster,
                                        onTriggerPreMatchAlert = onTriggerPreMatchAlert,
                                        onJoinHubTournament = { item, ign, uid, done ->
                                            if (item.cloudDocId != null) {
                                                onJoinHubTournament(item, ign, uid, done)
                                            } else if (item.localId != null) {
                                                onJoinExternalTournament(item.localId, ign, uid, done)
                                            }
                                        }
                                    )

                                    2 -> PlayWalletsTabContent(
                                        wallet = playWallet,
                                        requests = walletRequests,
                                        ledger = walletLedger,
                                        paymentConfig = paymentConfig,
                                        gStrings = gStrings,
                                        cloudWallet = cloudWalletSummary,
                                        cloudLedger = cloudWalletLedger,
                                        onlineAuth = onlineAuth,
                                        pipraPayConfig = pipraPayConfig,
                                        pipraPayUiState = pipraPayUiState,
                                        defaultPayerName = defaultPayerName,
                                        defaultPayerContact = defaultPayerContact,
                                        onSignInGoogle = onSignInGoogleForOnline,
                                        onSubmitDeposit = onSubmitDeposit,
                                        onStartPipraPayDeposit = onStartPipraPayDeposit,
                                        onVerifyPendingPipraPay = onVerifyPipraPayPayment,
                                        onDiscardPendingPipraPay = onDiscardPendingPipraPay,
                                        onSubmitWithdraw = onSubmitWithdraw,
                                        onTransferToGame = onTransferTournamentToGame,
                                        onOpenTransactionHistory = { showTransactionHistoryScreen = true },
                                        securityAudit = securityAudit,
                                        onShowSecurityDetails = onShowSecurityDetails
                                    )

                                    3 -> PlayArmoryTabContent(
                                        wallet = playWallet,
                                        gStrings = gStrings,
                                        onBuyItem = onBuyArmoryItem,
                                        onEquipItem = onEquipArmoryItem,
                                        onRepairCar = { onRepairCarWithCoins { _, _ -> } }
                                    )
                                }
                            }
                        }

                        else -> {
                            val gameStats = leaderboardById[current.name]
                            Column(modifier = Modifier.fillMaxSize()) {
                                ActiveGameHeroHeader(
                                    game = current,
                                    stats = gameStats,
                                    skinPalette = skinPalette,
                                    entryFee = activeMatchFee,
                                    skillCharges = skillCharges,
                                    gStrings = gStrings,
                                    onUseSkill = { skillId, tipMsg ->
                                        onConsumeSkill(skillId) {
                                            GameSoundEngine.play(GameSoundEffect.SPECIAL)
                                            activeSkillTip = tipMsg
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )

                                activeSkillTip?.let { tip ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = skinPalette.accentBorder.copy(alpha = 0.2f),
                                        border = BorderStroke(1.dp, skinPalette.accentBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "⚡ $tip",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }

                                if (lastSettlement != null && lastSettlement.creditedAmount > 0.0) {
                                    TournamentSettlementBanner(
                                        receipt = lastSettlement,
                                        gStrings = gStrings,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                                    )
                                }

                                // Universal Voice Chat + Emoji Chat + Name Change strip across ALL native games
                                UniversalGameCommsStrip(
                                    gameId = current.name,
                                    matchId = "local_${current.name}_${currentUserId}",
                                    isOnlineMatch = false,
                                    localUid = onlineAuth?.uid,
                                    localDisplayName = effectivePlayerName,
                                    voiceSecondsRemaining = voiceSecondsRemaining,
                                    equippedVoicePackName = equippedVoicePack?.voiceShortLabel,
                                    equippedVoicePackGlyph = equippedVoicePack?.iconGlyph,
                                    nameChangeCardCharges = nameChangeCardCharges,
                                    onlineEmojiReactions = emptyList(),
                                    isBn = gStrings.isBn,
                                    onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                                    onSendOnlineEmoji = {},
                                    onUseNameChangeCard = onUseNameChangeCard,
                                    onOpenVoiceShop = {
                                        activeGame = null
                                        activeMatchFee = 0.0
                                        activeMatchWinPrize = 0.0
                                        selectedHubTab = 3
                                    }
                                )

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .background(skinPalette.feltSurface.copy(alpha = 0.08f))
                                ) {
                                    val settleAndRecord: (GameMatchResult, Int, Boolean, Int) -> Unit = { outcome, score, vsBot, acc ->
                                        onRecordMatch(current.name, outcome, score, vsBot, acc)
                                        if (activeMatchFee > 0.0) {
                                            val feeToSettle = activeMatchFee
                                            val prizeToSettle = activeMatchWinPrize.takeIf { it > 0.0 }
                                            activeMatchFee = 0.0
                                            activeMatchWinPrize = 0.0
                                            onSettleTournamentMatch(current.name, feeToSettle, outcome, prizeToSettle, vsBot)
                                        } else {
                                            onAwardMatchCoins(current.name, outcome, false)
                                            onRecordLeaderboardPoints(current.name, outcome, score)
                                        }
                                    }

                                    when (current) {
                                        ArenaGameId.LUDO -> LudoBoardScreen(
                                            initialVsBot = activeMatchVsBot,
                                            initialBotAccuracy = activeMatchBotAccuracy,
                                            onRecordMatch = settleAndRecord
                                        )
                                        ArenaGameId.SNAKES_LADDERS -> SnakesLaddersScreen(
                                            initialVsBot = activeMatchVsBot,
                                            initialBotAccuracy = activeMatchBotAccuracy,
                                            onRecordMatch = settleAndRecord,
                                            onExit = { activeGame = null }
                                        )
                                        ArenaGameId.CARROM -> CarromBoardScreen(
                                            initialVsBot = activeMatchVsBot,
                                            initialBotAccuracy = activeMatchBotAccuracy.coerceAtLeast(95),
                                            onRecordMatch = settleAndRecord,
                                            onExit = { activeGame = null }
                                        )
                                        ArenaGameId.BALL_POOL -> BallPoolScreen(
                                            initialVsBot = activeMatchVsBot,
                                            initialBotAccuracy = activeMatchBotAccuracy,
                                            onRecordMatch = settleAndRecord,
                                            onExit = { activeGame = null }
                                        )
                                        ArenaGameId.SHOLO_GUTI -> SholoGutiBoardScreen(
                                            initialVsBot = activeMatchVsBot,
                                            initialBotAccuracy = activeMatchBotAccuracy,
                                            onRecordMatch = settleAndRecord,
                                            onExit = { activeGame = null }
                                        )
                                        ArenaGameId.CHESS -> ChessBoardScreen(
                                            initialVsBot = activeMatchVsBot,
                                            initialBotAccuracy = activeMatchBotAccuracy,
                                            onRecordMatch = settleAndRecord
                                        )
                                        ArenaGameId.CONNECT_FOUR -> ConnectFourScreen(
                                            initialVsBot = activeMatchVsBot,
                                            initialBotAccuracy = activeMatchBotAccuracy,
                                            onRecordMatch = settleAndRecord
                                        )
                                        ArenaGameId.WAR_LAND -> WarLandScreen(
                                            playerDisplayName = effectivePlayerName,
                                            voiceSecondsRemaining = voiceSecondsRemaining,
                                            equippedVoicePackLabel = equippedVoicePack?.voiceShortLabel.orEmpty(),
                                            equippedVoicePackGlyph = equippedVoicePack?.iconGlyph.orEmpty(),
                                            nameChangeCardCharges = nameChangeCardCharges,
                                            isBengali = gStrings.isBn,
                                            onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                                            onUseNameChangeCard = onUseNameChangeCard,
                                            onOpenArmoryShop = {
                                                activeGame = null
                                                selectedHubTab = 3
                                            },
                                            onRecordMatch = settleAndRecord,
                                            onExit = { activeGame = null }
                                        )
                                        ArenaGameId.FRUIT_SLASH -> FruitSlashScreen(
                                            onRecordMatch = settleAndRecord,
                                            onExit = { activeGame = null }
                                        )
                                        ArenaGameId.STRIKE_ARENA -> StrikeArenaScreen(
                                            soundOn = soundEnabled,
                                            isBengali = gStrings.isBn,
                                            customPlayerName = effectivePlayerName,
                                            nameChangeCardCharges = nameChangeCardCharges,
                                            onUseNameChangeCard = onUseNameChangeCard,
                                            onOpenArmoryShop = {
                                                activeGame = null
                                                selectedHubTab = 3
                                            },
                                            onAwardCoins = { _, _ ->
                                                settleAndRecord(GameMatchResult.WIN, 500, activeMatchVsBot, activeMatchBotAccuracy)
                                            },
                                            onBackToHub = { activeGame = null }
                                        )
                                        ArenaGameId.CAR_RACING -> CarRacingScreen(
                                            soundOn = soundEnabled,
                                            isBengali = gStrings.isBn,
                                            customPlayerName = effectivePlayerName,
                                            nameChangeCardCharges = nameChangeCardCharges,
                                            carBodyId = PlayArmoryCatalog.equippedCarBodyId(playWallet),
                                            carGunId = PlayArmoryCatalog.equippedCarGunId(playWallet),
                                            carLauncherId = PlayArmoryCatalog.equippedCarLauncherId(playWallet),
                                            carHpPercent = PlayArmoryCatalog.carHpPercent(playWallet),
                                            gameCoins = playWallet.gameBalance,
                                            ownedArmoryIds = PlayArmoryCatalog.ownedItemSet(playWallet),
                                            initialBotAccuracy = activeMatchBotAccuracy,
                                            isTournamentMode = activeMatchFee > 0.0,
                                            onUseNameChangeCard = onUseNameChangeCard,
                                            onBuyArmoryItem = onBuyArmoryItem,
                                            onEquipArmoryItem = onEquipArmoryItem,
                                            onOpenArmoryShop = {
                                                activeGame = null
                                                selectedHubTab = 3
                                            },
                                            onSaveCarHp = onSaveCarHp,
                                            onRepairCarWithCoins = onRepairCarWithCoins,
                                            onRecordMatch = settleAndRecord,
                                            onBackToHub = { activeGame = null }
                                        )
                                        // Normally shown fullscreen above; kept for exhaustiveness
                                        ArenaGameId.BADMINTON -> BadmintonScreen(
                                            soundOn = soundEnabled,
                                            isBengali = gStrings.isBn,
                                            playerName = effectivePlayerName,
                                            localUid = onlineAuth?.uid ?: currentUserId.toString(),
                                            gameCoins = playWallet.gameBalance,
                                            botAccuracy = activeMatchBotAccuracy,
                                            entryFee = activeMatchFee,
                                            onRecordMatch = settleAndRecord,
                                            onExit = { activeGame = null }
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

    if (showTransactionHistoryScreen) {
        WalletTransactionHistoryScreen(
            requests = walletRequests,
            isBn = gStrings.isBn,
            onPruneOldHistory = onPruneWalletHistory,
            onBack = { showTransactionHistoryScreen = false }
        )
    }

    PipraPayCheckoutOverlay(
        uiState = pipraPayUiState,
        onRedirectSuccess = onPipraPayRedirectSuccess,
        onCheckoutCancelled = onPipraPayCheckoutCancelled,
        onManualVerifyNow = onVerifyPipraPayPayment,
        onDismissResult = onDismissPipraPayOverlay
    )
    }
}

@Composable
private fun FeaturedSpotlightGameCard(
    game: ArenaGameId,
    seatStatus: FirestoreMultiplayerRepository.LiveGameSeatStatus? = null,
    gStrings: GameUiStrings,
    onPlay: () -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    val bannerRes = gStrings.bannerResFor(game)
    val iconRes = gStrings.iconResFor(game)
    val darkVignette = Color(0xFF0A101E)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = royal.surfaceCard,
        border = BorderStroke(
            width = 1.4.dp,
            brush = Brush.linearGradient(
                listOf(Color(0xFFF5C76A), Color(0xFF38BDF8), Color(0xFFD9A23D))
            )
        ),
        shadowElevation = if (royal.isDark) 6.dp else 3.dp,
        modifier = Modifier
            .width(232.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onPlay)
            .testTag("featured_game_card_${game.name.lowercase()}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(142.dp)
        ) {
            Image(
                painter = painterResource(bannerRes),
                contentDescription = gStrings.gameTitle(game),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to darkVignette.copy(alpha = 0.18f),
                                0.45f to darkVignette.copy(alpha = 0.56f),
                                1.0f to darkVignette.copy(alpha = 0.96f)
                            )
                        )
                    )
            )

            // Top badge row
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = darkVignette.copy(alpha = 0.80f),
                    border = BorderStroke(1.dp, Color(0xFF22C58B).copy(alpha = 0.7f))
                ) {
                    val liveText = when {
                        seatStatus != null && !seatStatus.multiplayerEnabled -> "🔴 Paused"
                        seatStatus != null && seatStatus.activeSessions.any { !it.isFull } -> {
                            val s = seatStatus.activeSessions.first { !it.isFull }
                            "🟢 ${s.occupiedSeats}/${s.maxSeats} Live"
                        }
                        else -> "🔥 HOT"
                    }
                    Text(
                        text = liveText,
                        color = Color(0xFFA7F3D0),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFFF5C76A).copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.85f))
                ) {
                    Text(
                        text = gStrings.gameBadge(game),
                        color = Color(0xFFF5C76A),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // Bottom icon + title + quick play pill
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, Color(0xFFF5C76A), RoundedCornerShape(12.dp))
                ) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = gStrings.gameTitle(game),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (gStrings.isBn) "প্লে অ্যান্ড আর্ন" else "Play & Earn",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF5C76A),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFF5C76A),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = gStrings.playNow,
                            tint = Color(0xFF0A101E),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaGameMenuCard(
    game: ArenaGameId,
    stats: GameLeaderboardEntity?,
    selectedEntryFee: Double,
    seatStatus: FirestoreMultiplayerRepository.LiveGameSeatStatus? = null,
    gStrings: GameUiStrings,
    onPlay: () -> Unit,
    onRules: () -> Unit,
    modifier: Modifier = Modifier
) {
    val royal = LocalMidnightRoyalColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val cardScale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "menu_card_spring_${game.name}"
    )

    val bannerRes = gStrings.bannerResFor(game)
    val iconRes = gStrings.iconResFor(game)
    val darkVignette = Color(0xFF0B1220)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = royal.surfaceCard,
        border = BorderStroke(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                listOf(royal.gold.copy(alpha = 0.65f), royal.primary.copy(alpha = 0.45f), royal.borderDefault)
            )
        ),
        shadowElevation = if (royal.isDark) 5.dp else 3.dp,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = cardScale; scaleY = cardScale }
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onPlay
            )
            .testTag("game_card_${game.name.lowercase()}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Card Artwork Cover + Floating 3D Icon + Status Pills
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
            ) {
                Image(
                    painter = painterResource(bannerRes),
                    contentDescription = gStrings.gameTitle(game),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to darkVignette.copy(alpha = 0.16f),
                                    0.45f to darkVignette.copy(alpha = 0.48f),
                                    1.0f to darkVignette.copy(alpha = 0.94f)
                                )
                            )
                        )
                )

                // Top-Left Live Parallel Session Pill
                val paused = seatStatus != null && !seatStatus.multiplayerEnabled
                val pillColor = if (paused) Color(0xFFF05268) else Color(0xFF22C58B)
                val activeSess = seatStatus?.activeSessions?.firstOrNull { !it.isFull }
                val capLabel = "${seatStatus?.sessionCapPerMatch ?: FirestoreMultiplayerRepository.quickMatchSeatCap(game.name)}P"
                val pillText = when {
                    paused -> "🔴 Off"
                    activeSess != null -> "🟢 ${activeSess.occupiedSeats}/${activeSess.maxSeats}"
                    else -> "🟢 $capLabel"
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = darkVignette.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, pillColor.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = pillText,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (paused) Color(0xFFFCA5A5) else Color(0xFFA7F3D0),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                // Top-Right Royal Gold Game Badge
                Surface(
                    shape = RoundedCornerShape(50),
                    color = darkVignette.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.78f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = gStrings.gameBadge(game),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        color = Color(0xFFF5C76A),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                // Bottom-Left 3D Game Icon Medallion
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 8.dp)
                        .size(42.dp)
                        .shadow(8.dp, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            width = 1.6.dp,
                            brush = Brush.linearGradient(
                                listOf(Color(0xFFF5C76A), Color(0xFF258BFF))
                            ),
                            shape = RoundedCornerShape(12.dp)
                        )
                ) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = "${gStrings.gameTitle(game)} Icon",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Bottom-Right High Score / Reward Tag
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = darkVignette.copy(alpha = 0.84f),
                    border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.45f)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = if (stats != null && stats.highScore > 0) {
                            "🏆 ${stats.highScore}"
                        } else {
                            if (gStrings.isBn) "✦ আর্ন" else "✦ WIN"
                        },
                        color = Color(0xFFF5C76A),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            // Card Body: Title + Subtitle + Stats + Action Buttons
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = gStrings.gameTitle(game),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    ),
                    color = royal.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = gStrings.gameSubtitle(game),
                    style = MaterialTheme.typography.labelSmall.copy(
                        lineHeight = 14.sp,
                        fontSize = 11.sp
                    ),
                    color = royal.textSecondary,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // Compact Stats / Mode Highlight Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statusTag = when {
                        stats != null && stats.gamesPlayed > 0 ->
                            "${stats.winRatePercent().roundToInt()}% ${gStrings.winRateLabel}"
                        else -> if (gStrings.isBn) "১০০% ক্যাশব্যাক" else "100% Cashback"
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = royal.successSoft
                    ) {
                        Text(
                            text = statusTag,
                            color = royal.success,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (seatStatus != null && seatStatus.waitingPlayerNames.isNotEmpty() && !seatStatus.isServerBusy) {
                        Text(
                            text = "● ${seatStatus.waitingPlayerNames.first()}",
                            color = royal.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 72.dp)
                        )
                    }
                }

                // Bottom Action Row inside Card
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPlay,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = royal.primary,
                            contentColor = royal.onPrimary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("play_${game.name.lowercase()}_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (selectedEntryFee > 0.0) {
                                "Play ৳${selectedEntryFee.toInt()}"
                            } else {
                                if (gStrings.isBn) "খেলুন" else "Play"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onRules,
                        border = BorderStroke(1.dp, royal.borderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = royal.gold),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .size(42.dp)
                            .testTag("rules_${game.name.lowercase()}_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = gStrings.rules,
                            modifier = Modifier.size(18.dp),
                            tint = royal.gold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveGameHeroHeader(
    game: ArenaGameId,
    stats: GameLeaderboardEntity?,
    skinPalette: BoardSkinPalette,
    entryFee: Double,
    skillCharges: Map<String, Int>,
    gStrings: GameUiStrings,
    onUseSkill: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val royal = LocalMidnightRoyalColors.current
    val iconRes = gStrings.iconResFor(game)
    val recommendedSkillId = when (game) {
        ArenaGameId.CHESS, ArenaGameId.SHOLO_GUTI, ArenaGameId.CONNECT_FOUR -> PlayArmoryCatalog.SKILL_CHESS_HINT
        ArenaGameId.LUDO, ArenaGameId.SNAKES_LADDERS -> PlayArmoryCatalog.SKILL_LUDO_REROLL
        ArenaGameId.WAR_LAND, ArenaGameId.CARROM, ArenaGameId.BALL_POOL, ArenaGameId.FRUIT_SLASH, ArenaGameId.STRIKE_ARENA, ArenaGameId.CAR_RACING, ArenaGameId.BADMINTON -> PlayArmoryCatalog.SKILL_UNDO_PASS
    }
    val recommendedSkill = PlayArmoryCatalog.itemById(recommendedSkillId)
    val chargeCount = skillCharges[recommendedSkillId] ?: 0

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = royal.surfaceCard,
        border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, royal.gold, RoundedCornerShape(12.dp))
                ) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = gStrings.gameTitle(game),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = gStrings.gameTitle(game),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = royal.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            entryFee > 0.0 -> "🏆 ৳${entryFee.toInt()} Play & Earn (100% Cashback)"
                            stats != null && stats.gamesPlayed > 0 ->
                                "${gStrings.highScoreLabel}: ${stats.highScore} • ${gStrings.winRateLabel}: ${stats.winRatePercent().roundToInt()}%"
                            else -> gStrings.gameBadge(game)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = royal.gold
                    )
                }
            }

            if (recommendedSkill != null && chargeCount > 0) {
                FilterChip(
                    selected = true,
                    onClick = {
                        val tip = if (gStrings.isBn) {
                            "${recommendedSkill.titleBn} চালু হয়েছে! ${recommendedSkill.descBn}"
                        } else {
                            "${recommendedSkill.titleEn} activated! ${recommendedSkill.descEn}"
                        }
                        onUseSkill(recommendedSkill.id, tip)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = royal.success,
                        selectedLabelColor = Color.White
                    ),
                    label = {
                        Text(
                            text = "${recommendedSkill.iconGlyph} x$chargeCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                    },
                    modifier = Modifier.testTag("active_game_use_skill_chip")
                )
            }
        }
    }
}
