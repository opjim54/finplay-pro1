package com.example.ui.viewmodel

import android.app.Activity
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.GoogleAccountSignInOutcome
import com.example.data.games.CloudBroadcastDoc
import com.example.data.games.CloudTournamentDoc
import com.example.data.games.CloudTournamentEntryDoc
import com.example.data.games.CloudWalletLedgerDoc
import com.example.data.games.CloudWalletSummaryDoc
import com.example.data.games.FirestoreMultiplayerRepository
import com.example.data.games.FirestoreTournamentRepository
import com.example.data.games.MultiplayerRoomDoc
import com.example.data.games.PlayWalletRepository
import com.example.data.games.RoomEmojiReactionDoc
import com.example.data.games.TournamentHubItem
import com.example.data.games.TournamentLeaderboardEntry
import com.example.data.games.TournamentSettlementReceipt
import com.example.data.local.BroadcastNotificationEntity
import com.example.data.local.ExternalTournamentEntity
import com.example.data.local.ExternalTournamentEntryEntity
import com.example.data.local.GameBotConfigEntity
import com.example.data.local.GameMatchResult
import com.example.data.local.PlayWalletEntity
import com.example.data.local.PlayWalletLedgerEntity
import com.example.data.local.PlayWalletRequestEntity
import com.example.data.local.TournamentTierConfigEntity
import com.example.data.local.WalletPaymentChannel
import com.example.data.repository.FinanceRepository
import com.example.domain.NotificationHelper
import com.example.domain.games.PlayArmoryCatalog
import com.example.domain.games.PlayPaymentConfig
import com.example.payment.piprapay.CloudIdempotencyOutcome
import com.example.payment.piprapay.PendingPipraPaySession
import com.example.payment.piprapay.PipraPayApiClient
import com.example.payment.piprapay.PipraPayConfigRepository
import com.example.payment.piprapay.PipraPayDepositUiState
import com.example.payment.piprapay.PipraPayGlobalConfig
import com.example.payment.piprapay.PipraPayUiPhase
import com.example.security.SecurityAuditReport
import com.example.security.SecurityShield
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OnlineAuthProfile(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null
)

sealed interface MatchmakingScanState {
    data object Idle : MatchmakingScanState
    data class Scanning(
        val gameId: String,
        val tierLabel: String,
        val entryFee: Double,
        val winPrize: Double,
        val secondsRemaining: Int,
        val detectedPlayerNames: List<String>,
        val botAccuracyFallback: Int
    ) : MatchmakingScanState

    data class ServerBusy(
        val gameId: String,
        val activeSeats: Int,
        val maxSeats: Int,
        val message: String
    ) : MatchmakingScanState
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlayEarnViewModel(
    private val appContext: Context,
    private val repository: FinanceRepository
) : ViewModel() {

    private val walletRepo = repository.playWalletRepo
    private val multiplayerRepo = FirestoreMultiplayerRepository(appContext)
    private val cloudTournamentRepo = FirestoreTournamentRepository(appContext)
    private val pipraPayApi = PipraPayApiClient()
    private val pipraPayRepo = PipraPayConfigRepository(appContext)

    val pipraPayConfig: StateFlow<PipraPayGlobalConfig> = pipraPayRepo.observeGlobalConfig()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            pipraPayRepo.loadLocalFallbackConfig()
        )

    private val _pipraPayUiState = MutableStateFlow(
        PipraPayDepositUiState(
            pendingSession = pipraPayRepo.loadPendingSession(),
            isApiKeyConfigured = pipraPayApi.isApiKeyConfigured()
        )
    )
    val pipraPayUiState: StateFlow<PipraPayDepositUiState> = _pipraPayUiState.asStateFlow()
    private var pipraPayVerifyInFlight = false

    private val activeUserIdFlow = repository.prefsFlow
        .map { it.currentUserId }
        .distinctUntilChanged()

    val playWallet: StateFlow<PlayWalletEntity> = activeUserIdFlow
        .flatMapLatest { uid ->
            if (uid <= 0L) flowOf(PlayWalletEntity(ownerUserId = 0L))
            else walletRepo.observeWallet(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayWalletEntity(ownerUserId = 0L))

    val walletRequests: StateFlow<List<PlayWalletRequestEntity>> = activeUserIdFlow
        .flatMapLatest { uid ->
            if (uid <= 0L) flowOf(emptyList()) else walletRepo.observeUserRequests(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val walletLedger: StateFlow<List<PlayWalletLedgerEntity>> = activeUserIdFlow
        .flatMapLatest { uid ->
            if (uid <= 0L) flowOf(emptyList()) else walletRepo.observeLedger(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paymentConfig: StateFlow<PlayPaymentConfig> = walletRepo.observePaymentConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayPaymentConfig())

    val tournamentTiers: StateFlow<List<TournamentTierConfigEntity>> = walletRepo.observeAllTiers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val gameBotConfigs: StateFlow<Map<String, GameBotConfigEntity>> = walletRepo.observeAllBotConfigs()
        .map { list -> list.associateBy { it.gameId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val externalTournaments: StateFlow<List<ExternalTournamentEntity>> = walletRepo.observeExternalTournaments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val myExternalEntries: StateFlow<List<ExternalTournamentEntryEntity>> = activeUserIdFlow
        .flatMapLatest { uid ->
            if (uid <= 0L) flowOf(emptyList()) else walletRepo.observeUserExternalEntries(uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allExternalEntries: StateFlow<List<ExternalTournamentEntryEntity>> = walletRepo.observeAllExternalEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val broadcastNotifications: StateFlow<List<BroadcastNotificationEntity>> = walletRepo.observeBroadcastNotifications()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _liveSeatStatuses = MutableStateFlow<Map<String, FirestoreMultiplayerRepository.LiveGameSeatStatus>>(emptyMap())
    val liveSeatStatuses: StateFlow<Map<String, FirestoreMultiplayerRepository.LiveGameSeatStatus>> = _liveSeatStatuses.asStateFlow()

    private val _matchmakingScanState = MutableStateFlow<MatchmakingScanState>(MatchmakingScanState.Idle)
    val matchmakingScanState: StateFlow<MatchmakingScanState> = _matchmakingScanState.asStateFlow()
    private var scanJob: Job? = null

    private val _onlineAuth = MutableStateFlow<OnlineAuthProfile?>(readCurrentAuthProfile())
    val onlineAuth: StateFlow<OnlineAuthProfile?> = _onlineAuth.asStateFlow()

    val cloudWalletSummary: StateFlow<CloudWalletSummaryDoc?> = _onlineAuth
        .flatMapLatest { auth ->
            if (auth == null) flowOf(null) else multiplayerRepo.observeCloudWalletSummary()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val cloudWalletLedger: StateFlow<List<CloudWalletLedgerDoc>> = _onlineAuth
        .flatMapLatest { auth ->
            if (auth == null) flowOf(emptyList()) else multiplayerRepo.observeCloudWalletLedger()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cloudBroadcasts: StateFlow<List<CloudBroadcastDoc>> = _onlineAuth
        .flatMapLatest { auth ->
            if (auth == null) flowOf(emptyList()) else multiplayerRepo.observeCloudBroadcasts()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cloudTournaments: StateFlow<List<CloudTournamentDoc>> = _onlineAuth
        .flatMapLatest { auth ->
            if (auth == null) flowOf(emptyList()) else cloudTournamentRepo.observeTournaments()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tournamentLeaderboard: StateFlow<List<TournamentLeaderboardEntry>> = _onlineAuth
        .flatMapLatest { auth ->
            if (auth == null) flowOf(emptyList()) else cloudTournamentRepo.observeTop10Leaderboard()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _inspectedCloudTournamentId = MutableStateFlow<String?>(null)
    val inspectedCloudRoster: StateFlow<List<CloudTournamentEntryDoc>> = _inspectedCloudTournamentId
        .flatMapLatest { docId ->
            if (docId.isNullOrBlank() || _onlineAuth.value == null) flowOf(emptyList())
            else cloudTournamentRepo.observeTournamentEntries(docId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _joinedCloudEntries = MutableStateFlow<Map<String, CloudTournamentEntryDoc>>(emptyMap())
    val joinedCloudEntries: StateFlow<Map<String, CloudTournamentEntryDoc>> = _joinedCloudEntries.asStateFlow()

    private val seenCloudBroadcastIds = mutableSetOf<String>()
    private val alertedPreMatchIds = mutableSetOf<Long>()

    private val gamerPrefs = appContext.getSharedPreferences("fynplay_gamer_profile", Context.MODE_PRIVATE)
    private val _customPlayerName = MutableStateFlow(
        gamerPrefs.getString("custom_player_name", "")?.trim().orEmpty()
    )
    val customPlayerName: StateFlow<String> = _customPlayerName.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener {
        _onlineAuth.value = readCurrentAuthProfile()
        refreshLiveSeatStatuses()
    }

    init {
        runCatching { Firebase.auth.addAuthStateListener(authStateListener) }
        viewModelScope.launch {
            walletRepo.ensureDefaultGameConfigs()
            refreshLiveSeatStatuses()
        }
        viewModelScope.launch {
            activeUserIdFlow.collect { uid ->
                val pending = if (uid > 0L) pipraPayRepo.loadPendingSession(uid) else null
                _pipraPayUiState.value = _pipraPayUiState.value.copy(
                    pendingSession = pending,
                    isApiKeyConfigured = pipraPayApi.isApiKeyConfigured()
                )
                // Auto-deposit safety net: if the app was closed (or bKash app took over) after paying,
                // silently verify the unfinished session so the money is credited without user action.
                if (pending != null && pending.ppId.isNotBlank() && pipraPayApi.isApiKeyConfigured() &&
                    System.currentTimeMillis() - pending.createdAtMillis < 48L * 60L * 60L * 1000L
                ) {
                    kotlinx.coroutines.delay(1500L)
                    verifyPipraPayPayment(pending.ppId, silent = true)
                }
                if (uid > 0L && _customPlayerName.value.isBlank()) {
                    runCatching {
                        val db = com.example.data.local.AppDatabase.getInstance(appContext)
                        val dbName = db.userDao().getById(uid)?.displayName?.trim().orEmpty()
                        if (dbName.isNotBlank()) {
                            _customPlayerName.value = dbName
                            _onlineAuth.value = readCurrentAuthProfile()
                        }
                    }
                }
            }
        }
        // Listen for real-time Firestore broadcasts & fire heads-up Android Push Notifications
        viewModelScope.launch {
            var initialized = false
            cloudBroadcasts.collect { list ->
                if (!initialized) {
                    list.forEach { seenCloudBroadcastIds.add(it.id) }
                    initialized = true
                } else {
                    list.firstOrNull { it.id !in seenCloudBroadcastIds }?.let { fresh ->
                        seenCloudBroadcastIds.add(fresh.id)
                        NotificationHelper.postBroadcastPushNotification(
                            context = appContext,
                            broadcastId = fresh.id.hashCode().toLong(),
                            title = fresh.title,
                            message = fresh.message,
                            priority = fresh.priority
                        )
                        _feedbackMessage.value = "[${fresh.priority}] ${fresh.title}: ${fresh.message}"
                    }
                }
            }
        }
    }

    fun pruneExpiredWalletHistory() {
        viewModelScope.launch {
            walletRepo.pruneOldWalletHistory()
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        runCatching { Firebase.auth.removeAuthStateListener(authStateListener) }
        super.onCleared()
    }

    private fun readCurrentAuthProfile(): OnlineAuthProfile? {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return null
        val custom = runCatching { _customPlayerName.value.trim() }.getOrDefault("")
        return OnlineAuthProfile(
            uid = user.uid,
            displayName = custom.takeIf { it.isNotBlank() }
                ?: user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
                ?: "FynPlay Player",
            email = user.email.orEmpty(),
            photoUrl = user.photoUrl?.toString()
        )
    }

    private val _activeRoomCode = MutableStateFlow<String?>(null)
    val activeRoomCode: StateFlow<String?> = _activeRoomCode.asStateFlow()

    val activeRoom: StateFlow<MultiplayerRoomDoc?> = _activeRoomCode
        .flatMapLatest { code ->
            if (code.isNullOrBlank()) flowOf(null) else multiplayerRepo.observeRoom(code)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeRoomEmojiReactions: StateFlow<List<RoomEmojiReactionDoc>> = _activeRoomCode
        .flatMapLatest { code ->
            if (code.isNullOrBlank()) flowOf(emptyList()) else multiplayerRepo.observeLatestRoomReactions(code)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentOnlineRooms: StateFlow<List<MultiplayerRoomDoc>> = _onlineAuth
        .flatMapLatest { auth ->
            if (auth == null) flowOf(emptyList()) else multiplayerRepo.observeMyRecentRooms()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedEntryFee = MutableStateFlow(0.0)
    val selectedEntryFee: StateFlow<Double> = _selectedEntryFee.asStateFlow()

    private val _selectedWinPrize = MutableStateFlow(0.0)
    val selectedWinPrize: StateFlow<Double> = _selectedWinPrize.asStateFlow()

    private val _lastSettlement = MutableStateFlow<TournamentSettlementReceipt?>(null)
    val lastSettlement: StateFlow<TournamentSettlementReceipt?> = _lastSettlement.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _securityAudit = MutableStateFlow(
        SecurityShield.currentAuditOverrideForTesting() ?: SecurityAuditReport(
            isDebuggerAttached = false,
            isRootIndicatorFound = false,
            isTestKeysBuild = false
        )
    )
    val securityAudit: StateFlow<SecurityAuditReport> = _securityAudit.asStateFlow()

    private val _securityRestrictionAlert = MutableStateFlow<SecurityAuditReport?>(null)
    val securityRestrictionAlert: StateFlow<SecurityAuditReport?> = _securityRestrictionAlert.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _securityAudit.value = SecurityShield.runIntegrityAudit(context = appContext)
        }
    }

    fun refreshSecurityAudit(): SecurityAuditReport {
        val latest = SecurityShield.runIntegrityAudit(context = appContext)
        _securityAudit.value = latest
        return latest
    }

    fun showSecurityRestrictionDetails() {
        val latest = refreshSecurityAudit()
        if (latest.restrictCriticalOperations) {
            _securityRestrictionAlert.value = latest
        }
    }

    fun dismissSecurityRestrictionAlert() {
        _securityRestrictionAlert.value = null
    }

    private fun blockIfDeviceCompromised(operationLabel: String): Boolean {
        val latest = refreshSecurityAudit()
        if (!latest.restrictCriticalOperations) return false
        _securityRestrictionAlert.value = latest
        _feedbackMessage.value = "$operationLabel blocked: ${latest.restrictionSummary}"
        return true
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun clearSettlement() {
        _lastSettlement.value = null
    }

    fun clearScanState() {
        scanJob?.cancel()
        _matchmakingScanState.value = MatchmakingScanState.Idle
    }

    fun selectTournamentFee(fee: Double, winPrize: Double = fee * 1.8) {
        _selectedEntryFee.value = fee.coerceAtLeast(0.0)
        _selectedWinPrize.value = winPrize.coerceAtLeast(0.0)
    }

    private suspend fun currentLocalUserId(): Long = repository.prefs.getSnapshot().currentUserId

    private fun decoratedPlayerName(): String {
        val avatar = PlayArmoryCatalog.avatarGlyph(playWallet.value.equippedAvatarId)
        val baseName = _customPlayerName.value.trim().takeIf { it.isNotBlank() }
            ?: _onlineAuth.value?.displayName
            ?: multiplayerRepo.currentUserDisplayName()
        return "$avatar $baseName".take(70)
    }

    fun effectivePlayerDisplayName(): String {
        return _customPlayerName.value.trim().takeIf { it.isNotBlank() }
            ?: _onlineAuth.value?.displayName?.takeIf { it.isNotBlank() }
            ?: multiplayerRepo.currentUserDisplayName()
    }

    fun refreshLiveSeatStatuses() {
        viewModelScope.launch {
            val map = withContext(Dispatchers.IO) {
                coroutineScope {
                    PlayWalletRepository.ALL_INBUILT_GAME_IDS.map { gid ->
                        async {
                            val cfg = walletRepo.getBotConfigOnce(gid)
                            gid to multiplayerRepo.fetchLiveSeatAvailability(
                                gameType = gid,
                                maxConcurrentSeats = cfg.maxConcurrentSeats,
                                multiplayerEnabled = cfg.multiplayerEnabled
                            )
                        }
                    }.awaitAll().toMap()
                }
            }
            _liveSeatStatuses.value = map
        }
    }

    /**
     * Smart Online Player Scan + Seat Capacity Check + Automatic Bot Fallback:
     * 1. Checks Admin's live seat cap for [gameId]. If full/disabled -> displays Server Busy alert.
     * 2. Deducts [tier.entryFee] cleanly once from Tournament/Winning balance.
     * 3. Scans Firestore for live real players for 5 seconds, showing real player names.
     *    - If a real human player joins -> opens live synced Online Multiplayer match with both real names!
     *    - If no real human player is found -> cancels temp room & launches the match vs Arena Bot
     *      locked to Admin's exact configured Bot Accuracy %!
     */
    fun startSmartMatchmaking(
        gameId: String,
        tier: TournamentTierConfigEntity,
        onBotFallbackLaunch: (botAccuracy: Int, entryFee: Double, winPrize: Double) -> Unit
    ) {
        if (blockIfDeviceCompromised("Matchmaking")) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            val botCfg = walletRepo.getBotConfigOnce(gameId)
            val seatStatus = multiplayerRepo.fetchLiveSeatAvailability(
                gameType = gameId,
                maxConcurrentSeats = botCfg.maxConcurrentSeats,
                multiplayerEnabled = botCfg.multiplayerEnabled
            )
            _liveSeatStatuses.value = _liveSeatStatuses.value + (gameId to seatStatus)

            if (seatStatus.isServerBusy) {
                _matchmakingScanState.value = MatchmakingScanState.ServerBusy(
                    gameId = gameId,
                    activeSeats = seatStatus.waitingRoomsCount,
                    maxSeats = seatStatus.maxConcurrentSeats,
                    message = "Multiplayer is currently paused by Admin for $gameId. Try offline Bot mode!"
                )
                return@launch
            }

            if (tier.entryFee > 0.0) {
                val entryRes = walletRepo.enterTournamentMatch(uid, gameId, tier.entryFee)
                if (entryRes.isFailure) {
                    _feedbackMessage.value = entryRes.exceptionOrNull()?.message
                        ?: "Insufficient Tournament Wallet balance"
                    return@launch
                }
                launch { multiplayerRepo.syncWalletSummaryToCloud(entryRes.getOrThrow()) }
            }

            _selectedEntryFee.value = tier.entryFee
            _selectedWinPrize.value = tier.winPrize
            _lastSettlement.value = null

            // If user is signed in with Google/Firebase, scan Firestore for real players across Session #1, #2...
            val isSignedInOnline = _onlineAuth.value != null
            var tempWaitingRoom: MultiplayerRoomDoc? = null

            if (isSignedInOnline) {
                val quickRes = multiplayerRepo.findOrCreateQuickMatch(
                    gameType = gameId,
                    playerDisplayLabel = decoratedPlayerName(),
                    entryFee = tier.entryFee
                )
                val room = quickRes.getOrNull()
                if (room != null && room.status == "PLAYING" && room.memberUids.size >= 2) {
                    // Instant real player match found in Session #N!
                    _matchmakingScanState.value = MatchmakingScanState.Idle
                    _activeRoomCode.value = room.roomCode
                    _feedbackMessage.value = "Session #${room.sessionNumber} matched (${room.memberUids.size}/${seatStatus.sessionCapPerMatch}): ${room.hostName} vs ${room.guestName.ifBlank { "Squad" }}!"
                    return@launch
                }
                tempWaitingRoom = room
            }

            // Animated 5-second radar scan checking for incoming real player
            for (sec in 5 downTo 1) {
                _matchmakingScanState.value = MatchmakingScanState.Scanning(
                    gameId = gameId,
                    tierLabel = tier.tierLabel,
                    entryFee = tier.entryFee,
                    winPrize = tier.winPrize,
                    secondsRemaining = sec,
                    detectedPlayerNames = seatStatus.waitingPlayerNames,
                    botAccuracyFallback = botCfg.botAccuracyPercent
                )
                delay(1000L)

                if (tempWaitingRoom != null) {
                    val latest = multiplayerRepo.observeRoom(tempWaitingRoom.roomCode).firstOrNull()
                    if (latest != null && latest.status == "PLAYING" && latest.guestUid.isNotBlank()) {
                        _matchmakingScanState.value = MatchmakingScanState.Idle
                        _activeRoomCode.value = latest.roomCode
                        _feedbackMessage.value = "Player joined: ${latest.guestName}!"
                        return@launch
                    }
                }
            }

            // No real online opponent joined within 5s -> cancel temp waiting room & fall back to Admin-configured Bot
            if (tempWaitingRoom != null) {
                runCatching { multiplayerRepo.cancelOrForfeitRoom(tempWaitingRoom) }
            }
            _matchmakingScanState.value = MatchmakingScanState.Idle
            _feedbackMessage.value = "No online player free — Matched vs Arena Bot (${botCfg.botAccuracyPercent}% Accuracy)"
            onBotFallbackLaunch(botCfg.botAccuracyPercent, tier.entryFee, tier.winPrize)
        }
    }

    // ---- External Esports Tournaments (Free Fire etc.) ----

    fun inspectTournamentRoster(cloudDocId: String?) {
        _inspectedCloudTournamentId.value = cloudDocId
    }

    fun joinHubTournament(
        item: TournamentHubItem,
        inGameName: String,
        inGameUid: String,
        onSuccess: () -> Unit = {}
    ) {
        if (blockIfDeviceCompromised("Tournament entry")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            val cloudDocId = item.cloudDocId
            val localId = item.localId

            // 1. If local mirror exists, perform atomic local join + fee deduction first
            if (localId != null && externalTournaments.value.any { it.id == localId }) {
                walletRepo.joinExternalTournament(uid, localId, inGameName, inGameUid)
                    .onSuccess { entry ->
                        launch {
                            val updated = walletRepo.getWalletOnce(uid)
                            multiplayerRepo.syncWalletSummaryToCloud(updated)
                            if (entry.entryFeePaid > 0.0) {
                                multiplayerRepo.appendCloudWalletLedgerEntry(
                                    walletBucket = "TOURNAMENT",
                                    kind = "EXTERNAL_TOURNAMENT_ENTRY",
                                    amountDelta = -entry.entryFeePaid,
                                    note = "Joined ${item.title} as ${entry.inGameName}"
                                )
                            }
                            if (cloudDocId != null && _onlineAuth.value != null) {
                                cloudTournamentRepo.joinCloudTournamentAtomic(
                                    tournamentDocId = cloudDocId,
                                    usernameSnapshot = entry.usernameSnapshot.ifBlank { decoratedPlayerName() },
                                    inGameName = entry.inGameName,
                                    inGameUid = entry.inGameUid,
                                    entryFeePaid = entry.entryFeePaid
                                ).onSuccess { ce ->
                                    _joinedCloudEntries.value = _joinedCloudEntries.value + (cloudDocId to ce)
                                }
                            }
                            repository.triggerAdminMasterDriveAutoSync()
                        }
                        _feedbackMessage.value = "Joined ${item.title}! Room details & Live Roster unlocked."
                        onSuccess()
                    }
                    .onFailure { err ->
                        _feedbackMessage.value = err.message ?: "Could not join tournament"
                    }
                return@launch
            }

            // 2. Cloud-only tournament (launched from another device by Admin!)
            if (cloudDocId != null) {
                if (_onlineAuth.value == null) {
                    _feedbackMessage.value = "Sign in with Google to join live cloud tournaments"
                    return@launch
                }
                if (item.entryFee > 0.0) {
                    val feeRes = walletRepo.enterTournamentMatch(uid, item.gameCategory, item.entryFee)
                    if (feeRes.isFailure) {
                        _feedbackMessage.value = feeRes.exceptionOrNull()?.message
                            ?: "Insufficient Tournament Wallet balance"
                        return@launch
                    }
                }
                val username = _onlineAuth.value?.displayName ?: decoratedPlayerName()
                cloudTournamentRepo.joinCloudTournamentAtomic(
                    tournamentDocId = cloudDocId,
                    usernameSnapshot = username,
                    inGameName = inGameName,
                    inGameUid = inGameUid,
                    entryFeePaid = item.entryFee
                ).onSuccess { ce ->
                    _joinedCloudEntries.value = _joinedCloudEntries.value + (cloudDocId to ce)
                    launch {
                        val updated = walletRepo.getWalletOnce(uid)
                        multiplayerRepo.syncWalletSummaryToCloud(updated)
                        if (item.entryFee > 0.0) {
                            multiplayerRepo.appendCloudWalletLedgerEntry(
                                walletBucket = "TOURNAMENT",
                                kind = "EXTERNAL_TOURNAMENT_ENTRY",
                                amountDelta = -item.entryFee,
                                note = "Joined ${item.title} as ${ce.inGameName}"
                            )
                        }
                        repository.triggerAdminMasterDriveAutoSync()
                    }
                    _feedbackMessage.value = "Joined ${item.title} LIVE on Firestore! Roster updated."
                    onSuccess()
                }.onFailure { err ->
                    // Refund local fee if Firestore rejected the join
                    if (item.entryFee > 0.0) {
                        walletRepo.settleTournamentMatch(uid, item.gameCategory, item.entryFee, GameMatchResult.DRAW)
                    }
                    _feedbackMessage.value = err.message ?: "Could not join cloud tournament"
                }
            }
        }
    }

    fun joinExternalTournament(
        tournamentId: Long,
        inGameName: String,
        inGameUid: String,
        onSuccess: () -> Unit = {}
    ) {
        if (blockIfDeviceCompromised("Tournament entry")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.joinExternalTournament(uid, tournamentId, inGameName, inGameUid)
                .onSuccess { entry ->
                    launch {
                        val updated = walletRepo.getWalletOnce(uid)
                        multiplayerRepo.syncWalletSummaryToCloud(updated)
                        if (entry.entryFeePaid > 0.0) {
                            multiplayerRepo.appendCloudWalletLedgerEntry(
                                walletBucket = "TOURNAMENT",
                                kind = "EXTERNAL_TOURNAMENT_ENTRY",
                                amountDelta = -entry.entryFeePaid,
                                note = "Joined Free Fire Tournament (#$tournamentId) as ${entry.inGameName}"
                            )
                        }
                        if (_onlineAuth.value != null) {
                            val docId = FirestoreTournamentRepository.stableDocIdForLocal(tournamentId)
                            cloudTournamentRepo.joinCloudTournamentAtomic(
                                tournamentDocId = docId,
                                usernameSnapshot = entry.usernameSnapshot.ifBlank { decoratedPlayerName() },
                                inGameName = entry.inGameName,
                                inGameUid = entry.inGameUid,
                                entryFeePaid = entry.entryFeePaid
                            ).onSuccess { ce ->
                                _joinedCloudEntries.value = _joinedCloudEntries.value + (docId to ce)
                            }
                        }
                        repository.triggerAdminMasterDriveAutoSync()
                    }
                    _feedbackMessage.value = "Joined tournament! Room ID & Password unlocked on card."
                    onSuccess()
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "Could not join tournament"
                }
        }
    }

    /**
     * Automatically fires a high-priority pre-match Room ID & Password push alert
     * once when a joined player's live countdown enters the pre-match alert window.
     */
    fun triggerPreMatchRoomAlertIfDue(tournament: ExternalTournamentEntity) {
        if (tournament.id in alertedPreMatchIds) return
        alertedPreMatchIds.add(tournament.id)
        NotificationHelper.postTournamentRoomAlert(
            context = appContext,
            tournamentId = tournament.id,
            tournamentTitle = tournament.title,
            roomId = tournament.roomIdCode,
            roomPassword = tournament.roomPassword
        )
        _feedbackMessage.value = if (tournament.roomIdCode.isNotBlank()) {
            "🔥 ${tournament.title}: Room ID ${tournament.roomIdCode} | Pass ${tournament.roomPassword} — দ্রুত Free Fire-এ জয়েন করুন!"
        } else {
            "🔥 ${tournament.title} ম্যাচ শুরু হতে যাচ্ছে! দ্রুত Room ID/Pass চেক করে Free Fire-এ জয়েন করুন!"
        }
    }

    // ---- Google Sign-In for Online Multiplayer & Cloud Mirroring ----

    fun signInWithGoogleForOnline(activity: Activity) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                when (val outcome = repository.driveClient.signInWithGoogleAccount(activity)) {
                    is GoogleAccountSignInOutcome.Success -> {
                        _onlineAuth.value = readCurrentAuthProfile()
                        if (outcome.email.isNotBlank()) {
                            repository.prefs.setDriveConnection(
                                outcome.email,
                                authorized = outcome.firebaseUid != null
                            )
                        }
                        multiplayerRepo.syncWalletSummaryToCloud(playWallet.value)
                        refreshLiveSeatStatuses()
                        _feedbackMessage.value = "Signed in as ${outcome.displayName ?: outcome.email}"
                    }
                    is GoogleAccountSignInOutcome.Cancelled -> {
                        _feedbackMessage.value = "Google sign-in cancelled"
                    }
                    is GoogleAccountSignInOutcome.NoAccount -> {
                        _feedbackMessage.value = outcome.message
                    }
                    is GoogleAccountSignInOutcome.Error -> {
                        _feedbackMessage.value = outcome.message
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun signOutOnlineAccount() {
        viewModelScope.launch {
            _activeRoomCode.value = null
            repository.driveClient.signOutGoogleAccount()
            _onlineAuth.value = null
            _feedbackMessage.value = "Signed out from Online Multiplayer"
        }
    }

    // ---- Dual Wallet & Manual Deposit / Withdrawal ----

    fun submitDeposit(
        channel: WalletPaymentChannel,
        amount: Double,
        senderNumber: String,
        trxId: String,
        onSuccess: () -> Unit = {}
    ) {
        if (blockIfDeviceCompromised("Wallet deposit")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.submitDepositRequest(uid, channel, amount, senderNumber, trxId)
                .onSuccess { req ->
                    launch {
                        multiplayerRepo.mirrorWalletRequestToCloud(req)
                        repository.triggerAdminMasterDriveAutoSync()
                    }
                    _feedbackMessage.value = "Deposit request submitted (Pending Admin approval)"
                    onSuccess()
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "Deposit request failed"
                }
        }
    }

    fun submitWithdraw(
        channel: WalletPaymentChannel,
        amount: Double,
        receiverNumber: String,
        onSuccess: () -> Unit = {}
    ) {
        if (blockIfDeviceCompromised("Wallet withdrawal")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.submitWithdrawRequest(uid, channel, amount, receiverNumber)
                .onSuccess { req ->
                    launch {
                        multiplayerRepo.mirrorWalletRequestToCloud(req)
                        multiplayerRepo.syncWalletSummaryToCloud(walletRepo.getWalletOnce(uid))
                        multiplayerRepo.appendCloudWalletLedgerEntry(
                            walletBucket = "WINNING",
                            kind = "WITHDRAW_REQUESTED",
                            amountDelta = -amount,
                            note = "${channel.name} Winning Withdraw to $receiverNumber"
                        )
                        repository.triggerAdminMasterDriveAutoSync()
                    }
                    _feedbackMessage.value = "Withdrawal requested from Winning Coins! Admin alerted."
                    onSuccess()
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "Withdrawal failed"
                }
        }
    }

    /**
     * Strictly ONE-WAY transfer: Tournament Wallet -> Game Wallet.
     */
    fun transferTournamentToGame(amount: Double, onSuccess: () -> Unit = {}) {
        if (blockIfDeviceCompromised("Wallet transfer")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.transferTournamentToGameWallet(uid, amount)
                .onSuccess { updated ->
                    launch {
                        multiplayerRepo.syncWalletSummaryToCloud(updated)
                        multiplayerRepo.appendCloudWalletLedgerEntry(
                            walletBucket = "TOURNAMENT",
                            kind = "TRANSFER_TO_GAME_WALLET",
                            amountDelta = -amount,
                            note = "One-way transfer to Game Wallet"
                        )
                        repository.triggerAdminMasterDriveAutoSync()
                    }
                    _feedbackMessage.value = "Transferred ${amount.toInt()} to Game Wallet"
                    onSuccess()
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "Transfer failed"
                }
        }
    }

    // ---- Tournament Entry & 100% Loss Cashback Settlement ----

    fun enterTournamentMatch(
        gameId: String,
        entryFee: Double,
        onEntered: () -> Unit
    ) {
        if (blockIfDeviceCompromised("Game & tournament entry")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.enterTournamentMatch(uid, gameId, entryFee)
                .onSuccess { updated ->
                    if (entryFee > 0.0) {
                        launch {
                            multiplayerRepo.syncWalletSummaryToCloud(updated)
                            multiplayerRepo.appendCloudWalletLedgerEntry(
                                walletBucket = "TOURNAMENT",
                                kind = "TOURNAMENT_ENTRY",
                                amountDelta = -entryFee,
                                note = "$gameId Tournament Entry"
                            )
                        }
                    }
                    _lastSettlement.value = null
                    onEntered()
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "Insufficient Tournament Wallet balance"
                }
        }
    }

    fun settleTournamentMatch(
        gameId: String,
        entryFee: Double,
        outcome: GameMatchResult,
        explicitWinPrize: Double? = _selectedWinPrize.value.takeIf { it > 0.0 },
        isVsBot: Boolean = false
    ) {
        if (entryFee <= 0.0) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.settleTournamentMatch(
                userId = uid,
                gameId = gameId,
                entryFee = entryFee,
                outcome = outcome,
                explicitWinPrize = explicitWinPrize,
                isVsBot = isVsBot
            )
                .onSuccess { receipt ->
                    _lastSettlement.value = receipt
                    launch {
                        multiplayerRepo.syncWalletSummaryToCloud(receipt.updatedWallet)
                        if (receipt.creditedAmount > 0.0 && receipt.creditedWalletBucket != "NONE") {
                            multiplayerRepo.appendCloudWalletLedgerEntry(
                                walletBucket = receipt.creditedWalletBucket,
                                kind = when (outcome) {
                                    GameMatchResult.WIN -> "TOURNAMENT_WIN_PRIZE"
                                    GameMatchResult.LOSS -> "TOURNAMENT_LOSS_CASHBACK"
                                    GameMatchResult.DRAW -> "TOURNAMENT_DRAW_REFUND"
                                },
                                amountDelta = receipt.creditedAmount,
                                note = "$gameId Tournament ${outcome.name}"
                            )
                        }
                        val pointsEarned = when (outcome) {
                            GameMatchResult.WIN -> (150L + (entryFee * 2.0).toLong()).coerceIn(100L, 1500L)
                            GameMatchResult.DRAW -> 40L
                            GameMatchResult.LOSS -> 20L
                        }
                        if (_onlineAuth.value != null) {
                            cloudTournamentRepo.recordLeaderboardMatchPoints(
                                displayName = _onlineAuth.value?.displayName ?: decoratedPlayerName(),
                                avatarId = playWallet.value.equippedAvatarId,
                                pointsEarned = pointsEarned,
                                isWin = outcome == GameMatchResult.WIN,
                                coinsEarned = receipt.creditedAmount,
                                gameType = gameId
                            )
                        }
                        repository.triggerAdminMasterDriveAutoSync()
                    }
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message
                }
        }
    }

    /**
     * Records match points to the live Firestore Top 10 Tournament Leaderboard when signed in.
     */
    fun recordCloudLeaderboardPoints(
        gameType: String,
        outcome: GameMatchResult,
        score: Int,
        coinsEarned: Double = 0.0
    ) {
        val auth = _onlineAuth.value ?: return
        val basePoints = when (outcome) {
            GameMatchResult.WIN -> 120L
            GameMatchResult.DRAW -> 45L
            GameMatchResult.LOSS -> 15L
        }
        val scoreBonus = score.coerceIn(0, 3000).toLong() / 5L
        val totalPoints = (basePoints + scoreBonus).coerceIn(10L, 2500L)
        viewModelScope.launch {
            cloudTournamentRepo.recordLeaderboardMatchPoints(
                displayName = auth.displayName,
                avatarId = playWallet.value.equippedAvatarId,
                pointsEarned = totalPoints,
                isWin = outcome == GameMatchResult.WIN,
                coinsEarned = coinsEarned,
                gameType = gameType
            )
        }
    }

    /**
     * Awards Game Wallet coins after any free completed match.
     * Online Multiplayer & Invited Friend rooms yield 3x higher coins (75/35/20 vs 25/12/8).
     */
    fun awardMatchCompletionCoins(
        gameId: String,
        outcome: GameMatchResult,
        isOnlineOrFriend: Boolean
    ) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.awardMatchCompletionCoins(uid, gameId, outcome, isOnlineOrFriend)
                .onSuccess { receipt ->
                    if (isOnlineOrFriend) {
                        _lastSettlement.value = receipt
                    }
                    val modeTag = if (isOnlineOrFriend) "Online/Friend 3x Bonus" else "Offline Match"
                    val isBn = com.example.i18n.LanguageManager.gameStrings.value.isBn
                    _feedbackMessage.value = if (isBn) {
                        "🪙 ${gameId.replace('_', ' ')} ($modeTag): +${receipt.creditedAmount.toInt()} গেম কয়েন যোগ হয়েছে!"
                    } else {
                        "🪙 ${gameId.replace('_', ' ')} ($modeTag): +${receipt.creditedAmount.toInt()} Game Coins earned!"
                    }
                    launch {
                        multiplayerRepo.syncWalletSummaryToCloud(receipt.updatedWallet)
                        multiplayerRepo.appendCloudWalletLedgerEntry(
                            walletBucket = "GAME",
                            kind = if (isOnlineOrFriend) "ONLINE_MATCH_REWARD_3X" else "OFFLINE_MATCH_REWARD",
                            amountDelta = receipt.creditedAmount,
                            note = "$gameId ${outcome.name} ($modeTag)"
                        )
                        repository.triggerAdminMasterDriveAutoSync()
                    }
                }
        }
    }

    fun awardLiveGameCoins(gameId: String, coins: Int, reason: String) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L || coins <= 0) return@launch
            walletRepo.awardBonusGameCoins(uid, gameId, coins, reason)
                .onSuccess { updated ->
                    launch {
                        multiplayerRepo.syncWalletSummaryToCloud(updated)
                    }
                }
        }
    }

    // ---- Game Armory Shop (Game Wallet Coins ONLY) ----

    fun buyArmoryItem(itemId: String) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.purchaseArmoryItem(uid, itemId)
                .onSuccess { updated ->
                    val item = PlayArmoryCatalog.itemById(itemId)
                    launch {
                        multiplayerRepo.syncWalletSummaryToCloud(updated)
                        if (item != null && item.priceGameCoins > 0.0) {
                            multiplayerRepo.appendCloudWalletLedgerEntry(
                                walletBucket = "GAME",
                                kind = "ARMORY_PURCHASE",
                                amountDelta = -item.priceGameCoins,
                                note = "Bought ${item.titleEn}"
                            )
                        }
                    }
                    _feedbackMessage.value = "Purchased ${item?.titleEn ?: itemId}!"
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "Not enough Game Wallet coins"
                }
        }
    }

    fun equipArmoryItem(itemId: String) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.equipArmoryItem(uid, itemId)
                .onSuccess { updated ->
                    val item = PlayArmoryCatalog.itemById(itemId)
                    launch { multiplayerRepo.syncWalletSummaryToCloud(updated) }
                    if (item != null) {
                        _feedbackMessage.value = "Equipped ${item.titleEn}!"
                    }
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message
                }
        }
    }

    fun consumeSkill(skillId: String, onConsumed: () -> Unit) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.consumeSkillCharge(uid, skillId)
                .onSuccess {
                    onConsumed()
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "No skill charges remaining"
                }
        }
    }

    fun consumeVoiceSeconds(deltaSeconds: Int) {
        if (deltaSeconds <= 0) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.consumeVoiceSeconds(uid, deltaSeconds)
        }
    }

    fun saveCarHpPercent(hpPercent: Int) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.saveCarHpPercent(uid, hpPercent)
                .onSuccess { updated ->
                    launch { multiplayerRepo.syncWalletSummaryToCloud(updated) }
                }
        }
    }

    fun repairCarWithCoins(onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) {
                onComplete(false, "Sign in required")
                return@launch
            }
            walletRepo.repairCarWithCoins(uid)
                .onSuccess { (updated, cost) ->
                    if (cost > 0.0) {
                        launch {
                            multiplayerRepo.syncWalletSummaryToCloud(updated)
                            multiplayerRepo.appendCloudWalletLedgerEntry(
                                walletBucket = "GAME",
                                kind = "ARMORY_PURCHASE",
                                amountDelta = -cost,
                                note = "Apex Fury 3D Pit Garage Repair (100% HP)"
                            )
                            repository.triggerAdminMasterDriveAutoSync()
                        }
                        val msg = "🔧 Car repaired to 100% HP for 🪙${cost.toInt()} Coins!"
                        _feedbackMessage.value = msg
                        onComplete(true, msg)
                    } else {
                        val msg = "✅ Car is already at 100% HP!"
                        _feedbackMessage.value = msg
                        onComplete(true, msg)
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Not enough Game Coins to repair car"
                    _feedbackMessage.value = msg
                    onComplete(false, msg)
                }
        }
    }

    fun sendOnlineEmojiReaction(emoji: String) {
        val code = _activeRoomCode.value ?: return
        viewModelScope.launch {
            multiplayerRepo.sendRoomEmojiReaction(
                roomCode = code,
                senderName = decoratedPlayerName(),
                emoji = emoji
            ).onFailure { err ->
                _feedbackMessage.value = err.message
            }
        }
    }

    fun recordWarLandMatchResult(kills: Int, rank: Int, onComplete: (Double) -> Unit = {}) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            walletRepo.recordWarLandMatchReward(uid, kills, rank)
                .onSuccess { updated ->
                    val rankBonus = when (rank) {
                        1 -> 50.0
                        2 -> 30.0
                        3 -> 20.0
                        in 4..10 -> 10.0
                        else -> 5.0
                    }
                    val totalWon = rankBonus + (kills * 5.0).coerceAtLeast(0.0)
                    launch {
                        multiplayerRepo.syncWalletSummaryToCloud(updated)
                        multiplayerRepo.appendCloudWalletLedgerEntry(
                            walletBucket = "GAME",
                            kind = "MATCH_WIN",
                            amountDelta = totalWon,
                            note = "War Land 3D Battle Royale: Rank #$rank, $kills Kills"
                        )
                        if (_onlineAuth.value != null) {
                            val matchPoints = ((kills * 60L) + if (rank == 1) 400L else ((30 - rank).coerceAtLeast(1) * 12L))
                                .coerceIn(20L, 4000L)
                            cloudTournamentRepo.recordLeaderboardMatchPoints(
                                displayName = _onlineAuth.value?.displayName ?: decoratedPlayerName(),
                                avatarId = playWallet.value.equippedAvatarId,
                                pointsEarned = matchPoints,
                                isWin = rank == 1,
                                coinsEarned = totalWon,
                                gameType = "WAR_LAND"
                            )
                        }
                    }
                    _feedbackMessage.value = "🏆 War Land match finished! Earned +$totalWon Game Coins!"
                    onComplete(totalWon)
                }
                .onFailure { err ->
                    _feedbackMessage.value = err.message ?: "Failed to record match reward"
                }
        }
    }

    fun useNameChangeCard(newNickname: String, onComplete: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) {
                onComplete(false, "User not signed in")
                return@launch
            }
            val trimmed = newNickname.trim().take(18)
            if (trimmed.length < 3) {
                onComplete(false, "Nickname must be at least 3 characters")
                return@launch
            }
            walletRepo.consumeSkillCharge(uid, PlayArmoryCatalog.CARD_NAME_CHANGE)
                .onSuccess {
                    gamerPrefs.edit().putString("custom_player_name", trimmed).apply()
                    _customPlayerName.value = trimmed
                    _onlineAuth.value = readCurrentAuthProfile()
                    runCatching {
                        val db = com.example.data.local.AppDatabase.getInstance(appContext)
                        val user = db.userDao().getById(uid)
                        if (user != null) {
                            db.userDao().insertReplace(user.copy(displayName = trimmed))
                        }
                    }
                    _feedbackMessage.value = "🏷️ Player name changed to $trimmed!"
                    onComplete(true, "Name changed to $trimmed")
                }
                .onFailure { err ->
                    onComplete(false, err.message ?: "You need a Name Change Card from Game Shop (Armory)!")
                }
        }
    }

    // ---- Online Multiplayer Room Actions ----

    fun createOnlineRoom(gameType: String, publicRoom: Boolean, entryFee: Double) {
        if (blockIfDeviceCompromised("Online multiplayer")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            _isBusy.value = true
            try {
                val botCfg = walletRepo.getBotConfigOnce(gameType)
                val seatStatus = multiplayerRepo.fetchLiveSeatAvailability(
                    gameType = gameType,
                    maxConcurrentSeats = botCfg.maxConcurrentSeats,
                    multiplayerEnabled = botCfg.multiplayerEnabled
                )
                if (seatStatus.isServerBusy) {
                    _feedbackMessage.value = "Online multiplayer is paused for $gameType right now."
                    return@launch
                }
                if (entryFee > 0.0) {
                    val entryRes = walletRepo.enterTournamentMatch(uid, gameType, entryFee)
                    if (entryRes.isFailure) {
                        _feedbackMessage.value = entryRes.exceptionOrNull()?.message
                            ?: "Insufficient Tournament Wallet balance"
                        return@launch
                    }
                }
                multiplayerRepo.createRoom(
                    gameType = gameType,
                    hostDisplayLabel = decoratedPlayerName(),
                    publicRoom = publicRoom,
                    entryFee = entryFee,
                    sessionNumber = seatStatus.nextOpenSessionNumber
                ).onSuccess { room ->
                    _activeRoomCode.value = room.roomCode
                    if (room.sessionNumber > 1) {
                        _feedbackMessage.value = "Session #${room.sessionNumber - 1} full — Opened Session #${room.sessionNumber}!"
                    }
                    refreshLiveSeatStatuses()
                }.onFailure { err ->
                    if (entryFee > 0.0) {
                        walletRepo.settleTournamentMatch(uid, gameType, entryFee, GameMatchResult.DRAW)
                    }
                    _feedbackMessage.value = err.message ?: "Could not create room"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun joinOnlineRoom(code: String) {
        if (blockIfDeviceCompromised("Online multiplayer")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            _isBusy.value = true
            try {
                multiplayerRepo.joinRoomByCode(code, decoratedPlayerName())
                    .onSuccess { room ->
                        if (room.entryFee > 0.0 && room.guestUid == _onlineAuth.value?.uid) {
                            val entryRes = walletRepo.enterTournamentMatch(uid, room.gameType, room.entryFee)
                            if (entryRes.isFailure) {
                                runCatching { multiplayerRepo.cancelOrForfeitRoom(room) }
                                _feedbackMessage.value = entryRes.exceptionOrNull()?.message
                                    ?: "Insufficient Tournament Wallet balance to join this paid room."
                                return@launch
                            }
                        }
                        _activeRoomCode.value = room.roomCode
                        refreshLiveSeatStatuses()
                    }
                    .onFailure { err ->
                        _feedbackMessage.value = err.message ?: "Could not join room"
                    }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun startQuickMatch(gameType: String, entryFee: Double) {
        if (blockIfDeviceCompromised("Online quick match")) return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) return@launch
            _isBusy.value = true
            try {
                val botCfg = walletRepo.getBotConfigOnce(gameType)
                val seatStatus = multiplayerRepo.fetchLiveSeatAvailability(
                    gameType = gameType,
                    maxConcurrentSeats = botCfg.maxConcurrentSeats,
                    multiplayerEnabled = botCfg.multiplayerEnabled
                )
                if (seatStatus.isServerBusy) {
                    _feedbackMessage.value = "Online multiplayer is paused for $gameType right now."
                    return@launch
                }
                if (entryFee > 0.0) {
                    val entryRes = walletRepo.enterTournamentMatch(uid, gameType, entryFee)
                    if (entryRes.isFailure) {
                        _feedbackMessage.value = entryRes.exceptionOrNull()?.message
                            ?: "Insufficient Tournament Wallet balance"
                        return@launch
                    }
                }
                multiplayerRepo.findOrCreateQuickMatch(
                    gameType = gameType,
                    playerDisplayLabel = decoratedPlayerName(),
                    entryFee = entryFee
                ).onSuccess { room ->
                    _activeRoomCode.value = room.roomCode
                    _feedbackMessage.value = if (room.sessionNumber > 1 && room.memberUids.size <= 1) {
                        "Session #${room.sessionNumber - 1} full (max 6) — Auto-opened Session #${room.sessionNumber}!"
                    } else {
                        "Joined Session #${room.sessionNumber} (#${room.roomCode}) • ${room.memberUids.size}/${seatStatus.sessionCapPerMatch} Players"
                    }
                    refreshLiveSeatStatuses()
                }.onFailure { err ->
                    if (entryFee > 0.0) {
                        walletRepo.settleTournamentMatch(uid, gameType, entryFee, GameMatchResult.DRAW)
                    }
                    _feedbackMessage.value = err.message ?: "Quick match failed"
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun reopenRoom(roomCode: String) {
        if (blockIfDeviceCompromised("Online multiplayer")) return
        _activeRoomCode.value = roomCode
    }

    fun submitOnlineMove(
        roomCode: String,
        nextStatePayload: String,
        nextTurnUid: String,
        nextMoveCount: Int,
        lastMoveSummary: String,
        winnerUid: String = "",
        finished: Boolean = false
    ) {
        viewModelScope.launch {
            multiplayerRepo.submitMove(
                roomCode = roomCode,
                nextStatePayload = nextStatePayload,
                nextTurnUid = nextTurnUid,
                nextMoveCount = nextMoveCount,
                lastMoveSummary = lastMoveSummary,
                winnerUid = winnerUid,
                finished = finished
            ).onFailure { err ->
                _feedbackMessage.value = err.message ?: "Failed to sync move"
            }
        }
    }

    fun leaveOrForfeitActiveRoom() {
        val room = activeRoom.value
        _activeRoomCode.value = null
        if (room == null) return
        if (room.status == "FINISHED" || room.status == "CANCELLED") return
        viewModelScope.launch {
            val uid = currentLocalUserId()
            multiplayerRepo.cancelOrForfeitRoom(room)
            if (room.status == "WAITING" && room.entryFee > 0.0 && uid > 0L) {
                walletRepo.settleTournamentMatch(uid, room.gameType, room.entryFee, GameMatchResult.DRAW)
            } else if (room.status == "PLAYING" && room.entryFee > 0.0 && uid > 0L) {
                walletRepo.settleTournamentMatch(uid, room.gameType, room.entryFee, GameMatchResult.LOSS)
            }
        }
    }

    // ---- PipraPay Automatic Deposit Lifecycle ----

    fun startPipraPayDeposit(
        amount: Double,
        fullName: String,
        emailOrMobile: String,
        selectedMethod: String = "",
        onCheckoutOpened: () -> Unit = {}
    ) {
        if (blockIfDeviceCompromised("Auto deposit")) {
            _pipraPayUiState.value = _pipraPayUiState.value.copy(
                phase = PipraPayUiPhase.IDLE,
                errorMessage = "Auto deposit blocked: ${_securityAudit.value.restrictionSummary}"
            )
            return
        }
        viewModelScope.launch {
            val uid = currentLocalUserId()
            if (uid <= 0L) {
                _pipraPayUiState.value = _pipraPayUiState.value.copy(
                    errorMessage = "Please sign in to your account before making a deposit."
                )
                return@launch
            }
            val minDeposit = paymentConfig.value.minDeposit.coerceAtLeast(1.0)
            if (amount < minDeposit) {
                _pipraPayUiState.value = _pipraPayUiState.value.copy(
                    errorMessage = "Minimum deposit is ৳${minDeposit.toInt()}."
                )
                return@launch
            }
            if (!pipraPayApi.isApiKeyConfigured()) {
                _pipraPayUiState.value = _pipraPayUiState.value.copy(
                    isApiKeyConfigured = false,
                    errorMessage = "PIPRAPAY_API_KEY is not configured in AI Studio Secrets yet."
                )
                return@launch
            }

            val cleanMethod = selectedMethod.trim()
            _pipraPayUiState.value = _pipraPayUiState.value.copy(
                phase = PipraPayUiPhase.CREATING_CHARGE,
                errorMessage = null,
                statusMessage = if (cleanMethod.isNotEmpty()) {
                    "Opening $cleanMethod checkout via PipraPay..."
                } else {
                    "Creating secure PipraPay checkout session..."
                }
            )

            val activeConfig = pipraPayRepo.fetchLatestGlobalConfig(forceServer = false)
            val orderId = "FP-${uid}-${System.currentTimeMillis()}"
            val result = pipraPayApi.createCharge(
                rawBaseUrl = activeConfig.baseUrl,
                fullName = fullName,
                emailOrMobile = emailOrMobile,
                amount = amount,
                currency = activeConfig.currency,
                orderId = orderId,
                localUserId = uid,
                firebaseUid = _onlineAuth.value?.uid,
                preferredMethod = cleanMethod
            )

            result.onSuccess { charge ->
                val session = PendingPipraPaySession(
                    ppId = charge.ppId,
                    orderId = charge.orderId,
                    checkoutUrl = charge.checkoutUrl,
                    requestedAmount = charge.requestedAmount,
                    localUserId = uid,
                    baseUrl = activeConfig.baseUrl,
                    createdAtMillis = System.currentTimeMillis(),
                    selectedMethod = cleanMethod
                )
                pipraPayRepo.savePendingSession(session)
                _pipraPayUiState.value = _pipraPayUiState.value.copy(
                    phase = PipraPayUiPhase.CHECKOUT_OPEN,
                    activeSession = session,
                    pendingSession = session,
                    errorMessage = null,
                    statusMessage = ""
                )
                onCheckoutOpened()
            }.onFailure { err ->
                _pipraPayUiState.value = _pipraPayUiState.value.copy(
                    phase = PipraPayUiPhase.IDLE,
                    errorMessage = err.message ?: "Failed to create PipraPay checkout session."
                )
            }
        }
    }

    fun onPipraPayRedirectSuccess(returnedPpId: String?) {
        val resolvedPpId = returnedPpId?.trim().takeIf { !it.isNullOrBlank() }
            ?: _pipraPayUiState.value.activeSession?.ppId
            ?: _pipraPayUiState.value.pendingSession?.ppId
        if (resolvedPpId.isNullOrBlank()) {
            _pipraPayUiState.value = _pipraPayUiState.value.copy(
                phase = PipraPayUiPhase.FAILED,
                errorMessage = "Could not detect PipraPay payment reference ID. Please retry verification."
            )
            return
        }
        verifyPipraPayPayment(resolvedPpId)
    }

    fun onPipraPayCheckoutCancelled() {
        _pipraPayUiState.value = _pipraPayUiState.value.copy(
            phase = PipraPayUiPhase.CANCELLED,
            errorMessage = "Checkout was closed before return confirmation. If you already completed the transfer, tap Verify Payment Again."
        )
    }

    /**
     * Verifies a PipraPay payment and credits it. When the gateway still reports a non-final state
     * (pending / processing — common for a few seconds after bKash/Nagad confirm) or the network
     * blips, it re-checks automatically every few seconds instead of making the user tap again.
     */
    fun verifyPipraPayPayment(ppId: String, autoAttempt: Int = 0, silent: Boolean = false) {
        if (blockIfDeviceCompromised("Payment verification")) {
            if (!silent) {
                _pipraPayUiState.value = _pipraPayUiState.value.copy(
                    phase = PipraPayUiPhase.FAILED,
                    errorMessage = "Payment verification blocked: ${_securityAudit.value.restrictionSummary}"
                )
            }
            return
        }
        val cleanPpId = ppId.trim()
        if (cleanPpId.isEmpty() || pipraPayVerifyInFlight) return
        pipraPayVerifyInFlight = true

        viewModelScope.launch {
            try {
                val uid = currentLocalUserId()
                if (uid <= 0L) {
                    if (!silent) {
                        _pipraPayUiState.value = _pipraPayUiState.value.copy(
                            phase = PipraPayUiPhase.FAILED,
                            errorMessage = "No active user session found to credit."
                        )
                    }
                    return@launch
                }

                val pending = _pipraPayUiState.value.activeSession
                    ?.takeIf { it.ppId == cleanPpId }
                    ?: _pipraPayUiState.value.pendingSession?.takeIf { it.ppId == cleanPpId }
                    ?: pipraPayRepo.loadPendingSession(uid)

                val baseUrl = pending?.baseUrl?.takeIf { it.isNotBlank() }
                    ?: pipraPayConfig.value.baseUrl

                if (!silent) {
                    _pipraPayUiState.value = _pipraPayUiState.value.copy(
                        phase = PipraPayUiPhase.VERIFYING,
                        errorMessage = null,
                        statusMessage = "Verifying payment $cleanPpId directly with PipraPay..."
                    )
                }

                val verifyResult = pipraPayApi.verifyPayment(baseUrl, cleanPpId)
                verifyResult.onFailure { err ->
                    if (silent) return@launch
                    if (autoAttempt < 3) {
                        _pipraPayUiState.value = _pipraPayUiState.value.copy(
                            phase = PipraPayUiPhase.VERIFYING,
                            statusMessage = "Network slow — re-checking payment automatically..."
                        )
                        viewModelScope.launch {
                            kotlinx.coroutines.delay(3000L)
                            verifyPipraPayPayment(cleanPpId, autoAttempt + 1)
                        }
                        return@launch
                    }
                    _pipraPayUiState.value = _pipraPayUiState.value.copy(
                        phase = PipraPayUiPhase.FAILED,
                        errorMessage = err.message ?: "Could not reach PipraPay to verify payment. Tap Verify again."
                    )
                    return@launch
                }

                val verified = verifyResult.getOrThrow()
                if (!verified.isCompleted) {
                    val statusLower = verified.status.lowercase()
                    val isTerminalFailure = statusLower in setOf("cancelled", "canceled", "failed", "expired", "refunded")
                    if (silent) {
                        // Background check on app start: never pop UI for an unfinished payment
                        if (isTerminalFailure) {
                            pipraPayRepo.clearPendingSession()
                            _pipraPayUiState.value = _pipraPayUiState.value.copy(pendingSession = null)
                        }
                        return@launch
                    }
                    if (isTerminalFailure) {
                        pipraPayRepo.clearPendingSession()
                    } else if (autoAttempt < 10) {
                        // Still processing at the gateway: keep polling automatically (~45 s total)
                        _pipraPayUiState.value = _pipraPayUiState.value.copy(
                            phase = PipraPayUiPhase.VERIFYING,
                            errorMessage = null,
                            statusMessage = "Payment ${verified.status.uppercase()} — confirming automatically (${autoAttempt + 1}/10)..."
                        )
                        viewModelScope.launch {
                            kotlinx.coroutines.delay(4500L)
                            verifyPipraPayPayment(cleanPpId, autoAttempt + 1)
                        }
                        return@launch
                    }
                    _pipraPayUiState.value = _pipraPayUiState.value.copy(
                        phase = if (statusLower.startsWith("cancel")) PipraPayUiPhase.CANCELLED else PipraPayUiPhase.FAILED,
                        pendingSession = if (isTerminalFailure) null else _pipraPayUiState.value.pendingSession,
                        errorMessage = "PipraPay status: ${verified.status.uppercase()}. " +
                            if (isTerminalFailure) {
                                "This payment was not completed."
                            } else {
                                "If you just paid via bKash/Nagad/Rocket, wait a few seconds and tap Verify Payment Again."
                            }
                    )
                    return@launch
                }

                val creditAmount = verified.verifiedAmount.takeIf { it > 0.0 }
                    ?: pending?.requestedAmount
                    ?: 0.0

                if (creditAmount <= 0.0) {
                    _pipraPayUiState.value = _pipraPayUiState.value.copy(
                        phase = PipraPayUiPhase.FAILED,
                        errorMessage = "PipraPay verified the payment, but returned an invalid amount."
                    )
                    return@launch
                }

                val resolvedMethod = verified.paymentMethod.takeIf {
                    it.isNotBlank() && !it.equals("PipraPay", ignoreCase = true)
                } ?: pending?.selectedMethod?.takeIf { it.isNotBlank() }
                    ?: verified.paymentMethod.ifBlank { "PipraPay" }

                val creditPpId = verified.ppId.ifBlank { cleanPpId }
                // Cloud idempotency lock (prevents cross-device duplicate crediting for signed-in users)
                val cloudLock = pipraPayRepo.acquireCloudIdempotencyLock(
                    ppId = creditPpId,
                    orderId = pending?.orderId ?: "PP-$cleanPpId",
                    verifiedAmount = creditAmount,
                    paymentMethod = resolvedMethod,
                    gatewayTrxId = verified.transactionId
                )
                if (cloudLock is CloudIdempotencyOutcome.AlreadyCredited) {
                    pipraPayRepo.clearPendingSession()
                    _pipraPayUiState.value = _pipraPayUiState.value.copy(
                        phase = PipraPayUiPhase.IDLE,
                        activeSession = null,
                        pendingSession = null,
                        errorMessage = null
                    )
                    _feedbackMessage.value = "Payment ${verified.ppId} was already credited to your wallet."
                    return@launch
                }

                // Atomic local Room transaction (keyed strictly by PP:<ppId>)
                walletRepo.creditVerifiedPipraPayDeposit(
                    userId = uid,
                    ppId = creditPpId,
                    verifiedAmount = creditAmount,
                    paymentMethod = resolvedMethod,
                    senderNumber = verified.senderNumber,
                    gatewayTrxId = verified.transactionId
                ).onSuccess { (updatedWallet, freshlyCredited) ->
                    pipraPayRepo.clearPendingSession()
                    if (freshlyCredited) {
                        launch {
                            multiplayerRepo.syncWalletSummaryToCloud(updatedWallet)
                            multiplayerRepo.appendCloudWalletLedgerEntry(
                                walletBucket = "TOURNAMENT",
                                kind = "DEPOSIT_APPROVED",
                                amountDelta = creditAmount,
                                note = "PipraPay Auto Deposit ($resolvedMethod) • ${verified.ppId}"
                            )
                            repository.triggerAdminMasterDriveAutoSync()
                        }
                        _pipraPayUiState.value = _pipraPayUiState.value.copy(
                            phase = PipraPayUiPhase.CREDITED,
                            activeSession = null,
                            pendingSession = null,
                            creditedAmount = creditAmount,
                            creditedMethod = resolvedMethod,
                            creditedPpId = verified.ppId,
                            errorMessage = null,
                            statusMessage = "Instant deposit credited!"
                        )
                        _feedbackMessage.value = "৳${creditAmount.toInt()} auto-credited via PipraPay ($resolvedMethod)!"
                    } else {
                        _pipraPayUiState.value = _pipraPayUiState.value.copy(
                            phase = PipraPayUiPhase.IDLE,
                            activeSession = null,
                            pendingSession = null,
                            errorMessage = null
                        )
                        _feedbackMessage.value = "Payment ${verified.ppId} was already credited to your Tournament Wallet."
                    }
                }.onFailure { err ->
                    _pipraPayUiState.value = _pipraPayUiState.value.copy(
                        phase = PipraPayUiPhase.FAILED,
                        errorMessage = err.message ?: "Failed to credit wallet after verification. Tap Verify to retry."
                    )
                }
            } finally {
                pipraPayVerifyInFlight = false
            }
        }
    }

    fun dismissPipraPayOverlay() {
        _pipraPayUiState.value = _pipraPayUiState.value.copy(
            phase = PipraPayUiPhase.IDLE,
            activeSession = null,
            errorMessage = null,
            statusMessage = ""
        )
    }

    fun discardPendingPipraPaySession() {
        pipraPayRepo.clearPendingSession()
        _pipraPayUiState.value = _pipraPayUiState.value.copy(
            pendingSession = null,
            activeSession = null,
            errorMessage = null
        )
    }
}

class PlayEarnViewModelFactory(
    private val context: Context,
    private val repository: FinanceRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return PlayEarnViewModel(context.applicationContext, repository) as T
    }
}
