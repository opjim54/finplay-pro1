package com.example.ui.screens.games

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.GameMatchResult
import com.example.domain.games.ConquestArenaTheme
import com.example.domain.games.ConquestMode
import com.example.domain.games.ConquestMoveOption
import com.example.domain.games.DieDraftOption
import com.example.domain.games.GameSoundEffect
import com.example.domain.games.GameSoundEngine
import com.example.domain.games.MoveTacticTag
import com.example.domain.games.SnakesLaddersEngine
import com.example.domain.games.SnakesLaddersState
import com.example.domain.games.SnakesPhase
import com.example.domain.games.SnakesPlayer
import com.example.i18n.LanguageManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class ConquestPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val frameOuter: Color,
    val frameBorder: Color,
    val tileLight: Color,
    val tileDark: Color,
    val textPrimary: Color,
    val goldAccent: Color,
    val bridgeColor: Color,
    val trapColor: Color,
    val safeColor: Color,
    val relicColor: Color
)

private fun paletteFor(theme: ConquestArenaTheme): ConquestPalette = when (theme) {
    ConquestArenaTheme.OBSIDIAN_CITADEL -> ConquestPalette(
        bgTop = Color(0xFF0A0F1D),
        bgBottom = Color(0xFF141B2D),
        frameOuter = Color(0xFF1E293B),
        frameBorder = Color(0xFFF5C76A),
        tileLight = Color(0xFF1E2A40),
        tileDark = Color(0xFF131C2E),
        textPrimary = Color(0xFFF8FAFC),
        goldAccent = Color(0xFFF5C76A),
        bridgeColor = Color(0xFF38BDF8),
        trapColor = Color(0xFFEF4444),
        safeColor = Color(0xFF10B981),
        relicColor = Color(0xFFC084FC)
    )
    ConquestArenaTheme.EMERALD_EMPIRE -> ConquestPalette(
        bgTop = Color(0xFF061B16),
        bgBottom = Color(0xFF0B2B23),
        frameOuter = Color(0xFF0F3D31),
        frameBorder = Color(0xFFFBBF24),
        tileLight = Color(0xFF144A3B),
        tileDark = Color(0xFF0C3328),
        textPrimary = Color(0xFFECFDF5),
        goldAccent = Color(0xFFFBBF24),
        bridgeColor = Color(0xFF34D399),
        trapColor = Color(0xFFF97316),
        safeColor = Color(0xFF38BDF8),
        relicColor = Color(0xFFE879F9)
    )
    ConquestArenaTheme.SOLAR_FORGE -> ConquestPalette(
        bgTop = Color(0xFF1C0C10),
        bgBottom = Color(0xFF2B1218),
        frameOuter = Color(0xFF451A1D),
        frameBorder = Color(0xFFFDBA74),
        tileLight = Color(0xFF3B1D22),
        tileDark = Color(0xFF261115),
        textPrimary = Color(0xFFFFF7ED),
        goldAccent = Color(0xFFFBBF24),
        bridgeColor = Color(0xFF60A5FA),
        trapColor = Color(0xFFFF4D4D),
        safeColor = Color(0xFF2DD4BF),
        relicColor = Color(0xFFF472B6)
    )
}

/**
 * Crown Conquest 3D — Strategic 3-Hero Tactical Board Game Screen.
 * Replaces the old single-token auto-move Snakes & Ladders with full tactical agency:
 * - Roll Dual Dice (Die A & Die B)
 * - Choose WHICH of your 3 Heroes (I, II, III) to move AND WHICH Die value (A, B, or A+B)
 * - Activate Tactical Cards (+2 Dash, Aegis Shield, Blink Swap)
 * - Capture enemy Heroes, seize Relics, vault Warp Bridges, dodge Lava Traps, and Crown 2 Heroes!
 */
@Composable
fun SnakesLaddersScreen(
    initialVsBot: Boolean = true,
    initialBotAccuracy: Int = 88,
    onRecordMatch: (outcome: GameMatchResult, score: Int, vsBot: Boolean, botAccuracy: Int) -> Unit = { _, _, _, _ -> },
    onExit: () -> Unit = {}
) {
    val gStrings by LanguageManager.gameStrings.collectAsStateWithLifecycle()
    val isBn = gStrings.isBn

    var playerCount by remember { mutableIntStateOf(2) }
    var vsBot by remember { mutableStateOf(initialVsBot) }
    var botAccuracy by remember { mutableIntStateOf(initialBotAccuracy.coerceIn(10, 100)) }
    var mode by remember { mutableStateOf(ConquestMode.TACTICAL) }
    var arenaTheme by remember { mutableStateOf(ConquestArenaTheme.OBSIDIAN_CITADEL) }
    var state by remember {
        mutableStateOf(
            SnakesLaddersEngine.newGame(
                playerCount = 2,
                playVsBot = initialVsBot,
                botAccuracy = initialBotAccuracy,
                mode = ConquestMode.TACTICAL
            )
        )
    }

    var isRollingDice by remember { mutableStateOf(false) }
    var rollingDieA by remember { mutableIntStateOf(1) }
    var rollingDieB by remember { mutableIntStateOf(1) }
    var selectedHeroIndex by remember { mutableIntStateOf(0) }
    var selectedDieOption by remember { mutableStateOf(DieDraftOption.SUM) }
    var showRules by remember { mutableStateOf(false) }
    var matchRecorded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val palette = remember(arenaTheme) { paletteFor(arenaTheme) }
    val legalMoves = remember(state) { SnakesLaddersEngine.legalMoves(state) }

    // Keep selectedHeroIndex & selectedDieOption valid whenever legalMoves change
    LaunchedEffect(state.phase, state.turnSequence, state.activeDashBoost, state.currentTurnIndex) {
        if (state.phase == SnakesPhase.CHOOSE_MOVE && legalMoves.isNotEmpty()) {
            val existing = legalMoves.firstOrNull {
                it.heroIndex == selectedHeroIndex && it.dieOption == selectedDieOption
            }
            if (existing == null) {
                // Auto-focus highest-value tactical move as default preview (user still chooses!)
                val preferred = legalMoves.firstOrNull { it.entersThrone }
                    ?: legalMoves.firstOrNull { it.capturesEnemy }
                    ?: legalMoves.firstOrNull { it.triggersBridge }
                    ?: legalMoves.firstOrNull { it.collectsRelic }
                    ?: legalMoves.firstOrNull { !it.triggersTrap }
                    ?: legalMoves.first()
                selectedHeroIndex = preferred.heroIndex
                selectedDieOption = preferred.dieOption
            }
        }
    }

    // Record match result once when GAME_OVER
    LaunchedEffect(state.phase, state.winner) {
        if (state.phase == SnakesPhase.GAME_OVER && !matchRecorded) {
            matchRecorded = true
            val human = state.players.firstOrNull()
            val winner = state.winner
            val outcome = if (winner != null && winner.id == 0) GameMatchResult.WIN else GameMatchResult.LOSS
            GameSoundEngine.play(if (outcome == GameMatchResult.WIN) GameSoundEffect.WIN else GameSoundEffect.CHECK)
            val score = (human?.crownPoints ?: 0) + (human?.crownedCount ?: 0) * 60
            onRecordMatch(outcome, score.coerceAtLeast(25), vsBot, botAccuracy)
        }
    }

    // Smart Bot automated turn (roll -> short tactical think pause -> execute best move)
    LaunchedEffect(state.currentTurnIndex, state.phase, state.turnSequence) {
        if (state.phase == SnakesPhase.GAME_OVER) return@LaunchedEffect
        val cur = state.currentPlayer
        if (!cur.isBot) return@LaunchedEffect

        if (state.phase == SnakesPhase.WAIT_ROLL && !isRollingDice) {
            delay(480L)
            isRollingDice = true
            repeat(6) {
                rollingDieA = Random.nextInt(1, 7)
                rollingDieB = Random.nextInt(1, 7)
                GameSoundEngine.play(GameSoundEffect.DICE_TICK)
                delay(55L)
            }
            isRollingDice = false
            state = SnakesLaddersEngine.rollDice(state)
        } else if (state.phase == SnakesPhase.CHOOSE_MOVE) {
            delay(680L)
            val next = SnakesLaddersEngine.executeBotTurnAfterRoll(state)
            if (next.lastEventBanner.contains("CAPTURED") || next.lastEventBanner.contains("CROWNED")) {
                GameSoundEngine.play(GameSoundEffect.CAPTURE)
            } else if (next.lastEventBanner.contains("TRAP")) {
                GameSoundEngine.play(GameSoundEffect.CHECK)
            } else {
                GameSoundEngine.play(GameSoundEffect.MOVE)
            }
            state = next
        }
    }

    fun restartMatch(
        newCount: Int = playerCount,
        newVsBot: Boolean = vsBot,
        newMode: ConquestMode = mode
    ) {
        playerCount = newCount
        vsBot = newVsBot
        mode = newMode
        matchRecorded = false
        isRollingDice = false
        state = SnakesLaddersEngine.newGame(
            playerCount = newCount,
            playVsBot = newVsBot,
            botAccuracy = botAccuracy,
            mode = newMode
        )
    }

    fun triggerHumanRoll() {
        if (isRollingDice || state.phase != SnakesPhase.WAIT_ROLL || state.currentPlayer.isBot) return
        scope.launch {
            isRollingDice = true
            repeat(7) {
                rollingDieA = Random.nextInt(1, 7)
                rollingDieB = Random.nextInt(1, 7)
                GameSoundEngine.play(GameSoundEffect.DICE_TICK)
                delay(50L)
            }
            isRollingDice = false
            state = SnakesLaddersEngine.rollDice(state)
        }
    }

    fun commitMove(move: ConquestMoveOption) {
        val next = SnakesLaddersEngine.applyMove(state, move)
        when {
            move.entersThrone -> GameSoundEngine.play(GameSoundEffect.WIN)
            move.capturesEnemy -> GameSoundEngine.play(GameSoundEffect.CAPTURE)
            move.triggersBridge || move.collectsRelic -> GameSoundEngine.play(GameSoundEffect.SPECIAL)
            move.triggersTrap -> GameSoundEngine.play(GameSoundEffect.CHECK)
            else -> GameSoundEngine.play(GameSoundEffect.MOVE)
        }
        state = next
    }

    if (showRules) {
        GameRulesModalSheet(gameId = ArenaGameId.SNAKES_LADDERS, onDismiss = { showRules = false })
    }

    val pulseTransition = rememberInfiniteTransition(label = "conquest_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(780, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val activePreviewMove = remember(legalMoves, selectedHeroIndex, selectedDieOption) {
        legalMoves.firstOrNull { it.heroIndex == selectedHeroIndex && it.dieOption == selectedDieOption }
            ?: legalMoves.firstOrNull { it.heroIndex == selectedHeroIndex }
            ?: legalMoves.firstOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgBottom)))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // ---- 1. ROYAL HEADER BAR ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onExit,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("conquest_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (isBn) "ফিরে যান" else "Back",
                        tint = palette.goldAccent
                    )
                }
                Column {
                    Text(
                        text = if (isBn) "⚔️ আয়রন ক্রাউন সিটাডেল" else "⚔️ Iron Crown Citadel",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.goldAccent
                    )
                    Text(
                        text = if (isBn) "অ্যাম্বুশ মাইন • গার্ডিয়ান গেট #৫৬ • ৩-হিরো হার্ডকোর" else "Ambush Mines • Guardian Gate #56 • Hardcore 3-Hero",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textPrimary.copy(alpha = 0.75f)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val all = ConquestArenaTheme.entries
                        arenaTheme = all[(all.indexOf(arenaTheme) + 1) % all.size]
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Palette, contentDescription = "Theme", tint = palette.goldAccent)
                }
                IconButton(
                    onClick = { showRules = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Rules", tint = palette.textPrimary)
                }
                IconButton(
                    onClick = { restartMatch() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("conquest_restart_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Restart", tint = palette.textPrimary)
                }
            }
        }

        // ---- 2. QUICK MODE & MATCH CONTROLS ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = vsBot,
                onClick = { restartMatch(newVsBot = !vsBot) },
                leadingIcon = { Icon(Icons.Default.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = {
                    Text(
                        text = if (vsBot) (if (isBn) "বট $botAccuracy%" else "Bot $botAccuracy%")
                        else (if (isBn) "পাস অ্যান্ড প্লে" else "Pass & Play"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.goldAccent.copy(alpha = 0.22f),
                    selectedLabelColor = palette.goldAccent,
                    labelColor = palette.textPrimary
                )
            )
            FilterChip(
                selected = mode == ConquestMode.TACTICAL,
                onClick = {
                    val nextMode = if (mode == ConquestMode.TACTICAL) ConquestMode.PURE_STRATEGY else ConquestMode.TACTICAL
                    restartMatch(newMode = nextMode)
                },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = {
                    Text(
                        text = if (mode == ConquestMode.TACTICAL) (if (isBn) "কার্ড মোড" else "Tactical Cards")
                        else (if (isBn) "পিওর বোর্ড" else "Pure Strategy"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.relicColor.copy(alpha = 0.25f),
                    selectedLabelColor = palette.relicColor,
                    labelColor = palette.textPrimary
                )
            )
            Spacer(Modifier.weight(1f))
            listOf(2, 3, 4).forEach { cnt ->
                val sel = playerCount == cnt
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sel) palette.goldAccent else Color.White.copy(alpha = 0.08f),
                    modifier = Modifier
                        .clickable { if (playerCount != cnt) restartMatch(newCount = cnt) }
                        .padding(vertical = 1.dp)
                ) {
                    Text(
                        text = "${cnt}P",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (sel) Color(0xFF0A0F1D) else palette.textPrimary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // ---- 3. PLAYER CROWN SCOREBOARD ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.players.forEachIndexed { idx, p ->
                val isTurn = idx == state.currentTurnIndex && state.phase != SnakesPhase.GAME_OVER
                val pColor = Color(p.color)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isTurn) pColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(
                        width = if (isTurn) 2.dp else 1.dp,
                        color = if (isTurn) palette.goldAccent else pColor.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(pColor)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = p.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "👑${p.crownedCount}/${SnakesLaddersEngine.CROWN_HEROES_TO_WIN}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.goldAccent
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${p.crownPoints}/${SnakesLaddersEngine.CROWN_POINTS_TO_WIN} pts",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary.copy(alpha = 0.85f)
                            )
                            Text(
                                text = "⚔️${p.capturesMade}",
                                fontSize = 10.sp,
                                color = Color(0xFFFCA5A5),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // ---- 4. LIVE EVENT & TACTICAL STATUS BANNER ----
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.frameOuter.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, palette.goldAccent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                AnimatedVisibility(
                    visible = state.lastEventBanner.isNotBlank(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Text(
                        text = state.lastEventBanner,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.goldAccent
                    )
                }
                Text(
                    text = when {
                        state.pendingMineSelect ->
                            if (isBn) "💣 যেকোনো খালি ঘরে (৪–৬২) ট্যাপ করে গোপন অ্যাম্বুশ মাইন পাতুন!" else "💣 Tap any open tile (4–62) on the board to plant a hidden Ambush Mine!"
                        state.pendingShieldSelect ->
                            if (isBn) "🛡️ যে হিরোকে শিল্ড দিতে চান তার উপরে ট্যাপ করুন (গেট #৫৬ ভাঙতে কাজে লাগবে)!" else "🛡️ Tap one of your Heroes below to grant Aegis Shield (breaks Guardian Gate #56)!"
                        state.pendingSwapSelect ->
                            if (isBn) "🌀 বোর্ডে যেকোনো শিল্ড-বিহীন প্রতিপক্ষ হিরোতে ট্যাপ করে সোয়াপ করুন!" else "🌀 Tap any unshielded ENEMY Hero on the board to Blink-Swap with Hero ${state.currentPlayer.heroes.getOrNull(selectedHeroIndex)?.romanLabel ?: "I"}!"
                        else -> state.statusLog
                    },
                    fontSize = 12.sp,
                    color = palette.textPrimary.copy(alpha = 0.92f),
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // ---- 5. 8×8 ROYAL TACTICAL ARENA BOARD ----
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.frameOuter,
            border = BorderStroke(2.5.dp, palette.frameBorder),
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .testTag("conquest_board_canvas")
        ) {
            ConquestBoardCanvas(
                state = state,
                palette = palette,
                legalMoves = legalMoves,
                selectedHeroIndex = selectedHeroIndex,
                selectedDieOption = selectedDieOption,
                pulseAlpha = pulseAlpha,
                onTapCell = { tappedCell ->
                    if (state.phase == SnakesPhase.GAME_OVER || state.currentPlayer.isBot) return@ConquestBoardCanvas
                    val cur = state.currentPlayer

                    // 0. Ambush Mine placement on any open Arena tile
                    if (state.pendingMineSelect) {
                        if (SnakesLaddersEngine.canPlantMineAt(state, tappedCell)) {
                            GameSoundEngine.play(GameSoundEffect.SPECIAL)
                            state = SnakesLaddersEngine.plantAmbushMine(state, tappedCell)
                        }
                        return@ConquestBoardCanvas
                    }

                    // 1. Blink Swap card targeting on enemy hero
                    if (state.pendingSwapSelect) {
                        val enemyTarget = state.players
                            .filter { it.id != cur.id }
                            .flatMap { p -> p.heroes.map { p.id to it } }
                            .firstOrNull { (_, h) -> h.position == tappedCell && !h.isShielded && !h.isCrowned }
                        if (enemyTarget != null) {
                            GameSoundEngine.play(GameSoundEffect.SPECIAL)
                            state = SnakesLaddersEngine.applySwapCard(
                                state = state,
                                myHeroIndex = selectedHeroIndex,
                                enemyPlayerId = enemyTarget.first,
                                enemyHeroIndex = enemyTarget.second.tokenIndex
                            )
                        }
                        return@ConquestBoardCanvas
                    }

                    // 2. Shield card targeting on own hero
                    if (state.pendingShieldSelect) {
                        val myHero = cur.heroes.firstOrNull { it.position == tappedCell && !it.isShielded && !it.isCrowned }
                        if (myHero != null) {
                            GameSoundEngine.play(GameSoundEffect.SPECIAL)
                            state = SnakesLaddersEngine.applyShieldCard(state, myHero.tokenIndex)
                        }
                        return@ConquestBoardCanvas
                    }

                    if (state.phase != SnakesPhase.CHOOSE_MOVE) return@ConquestBoardCanvas

                    // 3. Tapped a valid landing tile for the selected Hero -> execute immediately!
                    val exactMove = legalMoves.firstOrNull {
                        it.heroIndex == selectedHeroIndex &&
                            (it.landingPos == tappedCell || it.finalPos == tappedCell) &&
                            it.dieOption == selectedDieOption
                    } ?: legalMoves.firstOrNull {
                        it.heroIndex == selectedHeroIndex &&
                            (it.landingPos == tappedCell || it.finalPos == tappedCell)
                    }
                    if (exactMove != null) {
                        commitMove(exactMove)
                        return@ConquestBoardCanvas
                    }

                    // 4. Tapped one of your own heroes on the board -> select that hero!
                    val ownHero = cur.heroes.firstOrNull { it.position == tappedCell && !it.isCrowned }
                    if (ownHero != null) {
                        selectedHeroIndex = ownHero.tokenIndex
                        GameSoundEngine.play(GameSoundEffect.DICE_TICK)
                        return@ConquestBoardCanvas
                    }

                    // 5. Tapped a valid destination of ANY of your heroes -> execute it!
                    val anyHeroMove = legalMoves.firstOrNull {
                        it.landingPos == tappedCell || it.finalPos == tappedCell
                    }
                    if (anyHeroMove != null) {
                        commitMove(anyHeroMove)
                    }
                }
            )
        }

        // ---- 6. TACTICAL COMMAND DECK (DUAL DICE + HERO PICKER + ACTION CARDS) ----
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.frameOuter.copy(alpha = 0.94f),
            border = BorderStroke(1.2.dp, palette.goldAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val cur = state.currentPlayer
                val isHumanTurn = !cur.isBot && state.phase != SnakesPhase.GAME_OVER

                // Row A: Dual Dice Visuals + Roll / Execute Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TacticalDieFace(
                        value = if (isRollingDice) rollingDieA else state.dieA,
                        label = "A",
                        accent = palette.goldAccent,
                        highlighted = state.phase == SnakesPhase.CHOOSE_MOVE && selectedDieOption == DieDraftOption.DIE_A,
                        onClick = {
                            if (state.phase == SnakesPhase.CHOOSE_MOVE && isHumanTurn) {
                                selectedDieOption = DieDraftOption.DIE_A
                            }
                        }
                    )
                    TacticalDieFace(
                        value = if (isRollingDice) rollingDieB else state.dieB,
                        label = "B",
                        accent = palette.bridgeColor,
                        highlighted = state.phase == SnakesPhase.CHOOSE_MOVE && selectedDieOption == DieDraftOption.DIE_B,
                        onClick = {
                            if (state.phase == SnakesPhase.CHOOSE_MOVE && isHumanTurn) {
                                selectedDieOption = DieDraftOption.DIE_B
                            }
                        }
                    )

                    if (state.phase == SnakesPhase.WAIT_ROLL) {
                        Button(
                            onClick = { triggerHumanRoll() },
                            enabled = isHumanTurn && !isRollingDice,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.goldAccent,
                                contentColor = Color(0xFF0A0F1D)
                            ),
                            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("conquest_roll_dice_button")
                        ) {
                            Icon(Icons.Default.Casino, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isRollingDice -> if (isBn) "রোল হচ্ছে..." else "Rolling..."
                                    cur.isBot -> if (isBn) "বট ভাবছে..." else "Bot Thinking..."
                                    else -> if (isBn) "ডুয়াল ডাইস রোল" else "ROLL DUAL DICE"
                                },
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }
                    } else if (state.phase == SnakesPhase.CHOOSE_MOVE && isHumanTurn) {
                        val move = activePreviewMove
                        Button(
                            onClick = { if (move != null) commitMove(move) },
                            enabled = move != null,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when (move?.tag) {
                                    MoveTacticTag.THRONE -> palette.goldAccent
                                    MoveTacticTag.CAPTURE -> Color(0xFFE11D48)
                                    MoveTacticTag.BRIDGE -> palette.bridgeColor
                                    MoveTacticTag.RELIC -> palette.relicColor
                                    MoveTacticTag.TRAP -> Color(0xFFB91C1C)
                                    else -> Color(0xFF10B981)
                                },
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(vertical = 10.dp, horizontal = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("conquest_execute_move_button")
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (move != null) {
                                        val hLabel = cur.heroes.getOrNull(move.heroIndex)?.romanLabel ?: "I"
                                        "${move.tag.emoji} MOVE HERO $hLabel → #${move.finalPos}"
                                    } else {
                                        if (isBn) "চাল বাছাই করুন" else "Pick Move"
                                    },
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                                if (move != null) {
                                    Text(
                                        text = "${move.dieOption.label} (${move.steps} steps) • ${move.tag.label}",
                                        fontSize = 10.sp,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (state.phase == SnakesPhase.GAME_OVER) {
                                    "🏆 ${state.winner?.name ?: ""} Wins!"
                                } else {
                                    if (isBn) "🤖 বট কৌশল সাজাচ্ছে..." else "🤖 Bot planning 3-Hero move..."
                                },
                                color = palette.goldAccent,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                // Row B: Die Draft Chips (Die A / Die B / Sum A+B) during CHOOSE_MOVE
                if (state.phase == SnakesPhase.CHOOSE_MOVE && isHumanTurn) {
                    val dashAdd = if (state.activeDashBoost) 2 else 0
                    val draftList = buildList {
                        add(DieDraftOption.DIE_A to (state.dieA + dashAdd))
                        if (state.dieB != state.dieA) add(DieDraftOption.DIE_B to (state.dieB + dashAdd))
                        add(DieDraftOption.SUM to (state.dieA + state.dieB + dashAdd))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        draftList.forEach { (opt, steps) ->
                            val isSelected = selectedDieOption == opt
                            val available = legalMoves.any { it.dieOption == opt }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    !available -> Color.White.copy(alpha = 0.03f)
                                    isSelected -> palette.goldAccent.copy(alpha = 0.28f)
                                    else -> Color.White.copy(alpha = 0.08f)
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.8.dp else 1.dp,
                                    color = if (isSelected) palette.goldAccent else Color.White.copy(alpha = 0.18f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = available) {
                                        selectedDieOption = opt
                                        // If currently selected hero can't use this die, switch to a hero that can
                                        if (legalMoves.none { it.heroIndex == selectedHeroIndex && it.dieOption == opt }) {
                                            legalMoves.firstOrNull { it.dieOption == opt }?.let {
                                                selectedHeroIndex = it.heroIndex
                                            }
                                        }
                                    }
                                    .testTag("conquest_die_option_${opt.name.lowercase()}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "${opt.label} = +$steps",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (available) palette.textPrimary else palette.textPrimary.copy(alpha = 0.35f)
                                    )
                                    if (state.activeDashBoost) {
                                        Text(
                                            text = "⚡ Dash +2",
                                            fontSize = 9.sp,
                                            color = palette.goldAccent,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Row C: 3-Hero Selector Strip (Choose WHICH Hero to command!)
                if (state.phase != SnakesPhase.GAME_OVER && isHumanTurn) {
                    val pColor = Color(cur.color)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        cur.heroes.forEach { hero ->
                            val isSel = selectedHeroIndex == hero.tokenIndex
                            val moveForHero = legalMoves.firstOrNull {
                                it.heroIndex == hero.tokenIndex && it.dieOption == selectedDieOption
                            } ?: legalMoves.firstOrNull { it.heroIndex == hero.tokenIndex }
                            val canSelect = !hero.isCrowned && (state.phase == SnakesPhase.WAIT_ROLL || moveForHero != null || state.pendingShieldSelect || state.pendingSwapSelect)

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    hero.isCrowned -> palette.goldAccent.copy(alpha = 0.16f)
                                    isSel -> pColor.copy(alpha = 0.32f)
                                    else -> Color.White.copy(alpha = 0.06f)
                                },
                                border = BorderStroke(
                                    width = if (isSel && !hero.isCrowned) 2.dp else 1.dp,
                                    color = when {
                                        hero.isCrowned -> palette.goldAccent
                                        isSel -> palette.goldAccent
                                        else -> pColor.copy(alpha = 0.4f)
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 54.dp)
                                    .clickable(enabled = canSelect) {
                                        if (state.pendingShieldSelect && !hero.isShielded) {
                                            GameSoundEngine.play(GameSoundEffect.SPECIAL)
                                            state = SnakesLaddersEngine.applyShieldCard(state, hero.tokenIndex)
                                        } else {
                                            selectedHeroIndex = hero.tokenIndex
                                            if (moveForHero != null) {
                                                selectedDieOption = moveForHero.dieOption
                                            }
                                        }
                                    }
                                    .testTag("conquest_hero_card_${hero.tokenIndex}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = buildString {
                                            append("Hero ${hero.romanLabel}")
                                            if (hero.isShielded) append(" 🛡️")
                                            if (hero.isCrowned) append(" 👑")
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = palette.textPrimary
                                    )
                                    Text(
                                        text = when {
                                            hero.isCrowned -> if (isBn) "সিংহাসনে!" else "CROWNED"
                                            state.pendingShieldSelect && !hero.isShielded -> "Tap to Shield"
                                            moveForHero != null -> "${moveForHero.tag.emoji} → #${moveForHero.finalPos}"
                                            hero.position == 0 -> if (isBn) "বেস (0)" else "Base (0)"
                                            else -> "Tile #${hero.position}"
                                        },
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            hero.isCrowned -> palette.goldAccent
                                            moveForHero?.tag == MoveTacticTag.CAPTURE -> Color(0xFFFCA5A5)
                                            moveForHero?.tag == MoveTacticTag.BRIDGE -> palette.bridgeColor
                                            moveForHero?.tag == MoveTacticTag.TRAP -> Color(0xFFF87171)
                                            else -> palette.textPrimary.copy(alpha = 0.78f)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Row D: 4 Hardcore Tactical Power Cards (+2 Dash, Aegis Shield, Blink Swap, Ambush Mine)
                if (state.mode == ConquestMode.TACTICAL && state.phase != SnakesPhase.GAME_OVER && isHumanTurn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        TacticalCardChip(
                            emoji = "⚡",
                            label = if (isBn) "ড্যাশ" else "Dash",
                            count = cur.dashCards,
                            active = state.activeDashBoost,
                            enabled = cur.dashCards > 0 && state.phase == SnakesPhase.CHOOSE_MOVE && !state.activeDashBoost,
                            accent = palette.goldAccent,
                            onClick = {
                                GameSoundEngine.play(GameSoundEffect.SPECIAL)
                                state = SnakesLaddersEngine.activateDashCard(state)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("conquest_card_dash")
                        )
                        TacticalCardChip(
                            emoji = "🛡️",
                            label = if (isBn) "শিল্ড" else "Shield",
                            count = cur.shieldCards,
                            active = state.pendingShieldSelect,
                            enabled = cur.shieldCards > 0,
                            accent = palette.safeColor,
                            onClick = {
                                state = SnakesLaddersEngine.toggleShieldPicker(state)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("conquest_card_shield")
                        )
                        TacticalCardChip(
                            emoji = "🌀",
                            label = if (isBn) "সোয়াপ" else "Swap",
                            count = cur.swapCards,
                            active = state.pendingSwapSelect,
                            enabled = cur.swapCards > 0,
                            accent = palette.relicColor,
                            onClick = {
                                state = SnakesLaddersEngine.toggleSwapPicker(state)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("conquest_card_swap")
                        )
                        TacticalCardChip(
                            emoji = "💣",
                            label = if (isBn) "মাইন" else "Mine",
                            count = cur.mineCards,
                            active = state.pendingMineSelect,
                            enabled = cur.mineCards > 0,
                            accent = palette.trapColor,
                            onClick = {
                                state = SnakesLaddersEngine.toggleMinePicker(state)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("conquest_card_mine")
                        )
                    }
                }
            }
        }

        // ---- 7. COMPACT LEGEND ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            LegendPill("🌉", if (isBn) "ব্রিজ" else "Bridge", palette.bridgeColor)
            LegendPill("🔥", if (isBn) "ট্র্যাপ" else "Trap", palette.trapColor)
            LegendPill("🏰", if (isBn) "গেট ৫৬" else "Gate 56", Color(0xFFF97316))
            LegendPill("💣", if (isBn) "মাইন" else "Mine", Color(0xFFFCA5A5))
            LegendPill("💎", if (isBn) "রেলিক" else "Relic", palette.relicColor)
            LegendPill("👑", "64", palette.goldAccent)
        }

        // ---- 8. VICTORY BANNER CARD ----
        if (state.phase == SnakesPhase.GAME_OVER && state.winner != null) {
            val winner = state.winner!!
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF14213D),
                border = BorderStroke(2.dp, palette.goldAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("conquest_victory_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.EmojiEvents,
                        contentDescription = null,
                        tint = palette.goldAccent,
                        modifier = Modifier.size(38.dp)
                    )
                    Text(
                        text = if (isBn) "🏆 ${winner.name} বিজয়ী!" else "🏆 ${winner.name} Claims the Crown!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.goldAccent,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = state.winReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { restartMatch() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.goldAccent,
                                contentColor = Color(0xFF0A0F1D)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "আবার খেলুন" else "Play Again", fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = onExit,
                            border = BorderStroke(1.dp, palette.goldAccent),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBn) "হাব-এ ফিরুন" else "Exit Arena", color = palette.goldAccent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TacticalDieFace(
    value: Int,
    label: String,
    accent: Color,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) accent.copy(alpha = 0.25f) else Color(0xFF0F172A),
        border = BorderStroke(if (highlighted) 2.2.dp else 1.2.dp, if (highlighted) accent else accent.copy(alpha = 0.5f)),
        modifier = Modifier
            .size(54.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                val r = size.minDimension * 0.13f
                val l = size.width * 0.22f
                val m = size.width * 0.5f
                val ri = size.width * 0.78f
                val t = size.height * 0.22f
                val c = size.height * 0.5f
                val b = size.height * 0.78f
                val pips = when (value.coerceIn(1, 6)) {
                    1 -> listOf(Offset(m, c))
                    2 -> listOf(Offset(l, t), Offset(ri, b))
                    3 -> listOf(Offset(l, t), Offset(m, c), Offset(ri, b))
                    4 -> listOf(Offset(l, t), Offset(ri, t), Offset(l, b), Offset(ri, b))
                    5 -> listOf(Offset(l, t), Offset(ri, t), Offset(m, c), Offset(l, b), Offset(ri, b))
                    else -> listOf(Offset(l, t), Offset(ri, t), Offset(l, c), Offset(ri, c), Offset(l, b), Offset(ri, b))
                }
                pips.forEach { p ->
                    drawCircle(color = Color.White, radius = r, center = p)
                }
            }
            Text(
                text = label,
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 4.dp, top = 2.dp)
            )
        }
    }
}

@Composable
private fun TacticalCardChip(
    emoji: String,
    label: String,
    count: Int,
    active: Boolean,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            active -> accent.copy(alpha = 0.34f)
            enabled -> accent.copy(alpha = 0.14f)
            else -> Color.White.copy(alpha = 0.04f)
        },
        border = BorderStroke(
            width = if (active) 2.dp else 1.dp,
            color = if (enabled || active) accent else Color.White.copy(alpha = 0.12f)
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(emoji, fontSize = 14.sp)
            Spacer(Modifier.width(4.dp))
            Text(
                text = "$label ($count)",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled || active) Color.White else Color.White.copy(alpha = 0.38f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LegendPill(emoji: String, label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 11.sp)
        Spacer(Modifier.width(3.dp))
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun ConquestBoardCanvas(
    state: SnakesLaddersState,
    palette: ConquestPalette,
    legalMoves: List<ConquestMoveOption>,
    selectedHeroIndex: Int,
    selectedDieOption: DieDraftOption,
    pulseAlpha: Float,
    onTapCell: (Int) -> Unit
) {
    val tileTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val glyphPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    val selectedHeroMoves = remember(legalMoves, selectedHeroIndex) {
        legalMoves.filter { it.heroIndex == selectedHeroIndex }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(state.turnSequence, state.phase, state.pendingSwapSelect, state.pendingShieldSelect, state.pendingMineSelect, selectedHeroIndex, selectedDieOption) {
                detectTapGestures { offset ->
                    val cellW = size.width / SnakesLaddersEngine.GRID_DIM.toFloat()
                    val cellH = size.height / SnakesLaddersEngine.GRID_DIM.toFloat()
                    val col = (offset.x / cellW).toInt().coerceIn(0, SnakesLaddersEngine.GRID_DIM - 1)
                    val rowFromTop = (offset.y / cellH).toInt().coerceIn(0, SnakesLaddersEngine.GRID_DIM - 1)
                    val cell = SnakesLaddersEngine.visualRowColToCell(rowFromTop, col)
                    onTapCell(cell)
                }
            }
    ) {
        val dim = SnakesLaddersEngine.GRID_DIM
        val cellW = size.width / dim
        val cellH = size.height / dim

        fun cellCenter(cell: Int): Offset {
            val (rBottom, col) = SnakesLaddersEngine.cellToRowCol(cell)
            val rTop = dim - 1 - rBottom
            return Offset((col + 0.5f) * cellW, (rTop + 0.5f) * cellH)
        }

        val viewerId = if (state.isVsBot) 0 else state.currentPlayer.id

        // 1. Draw 8×8 Iron Citadel Grid
        for (rTop in 0 until dim) {
            for (c in 0 until dim) {
                val cell = SnakesLaddersEngine.visualRowColToCell(rTop, c)
                val left = c * cellW
                val top = rTop * cellH
                val isLight = (rTop + c) % 2 == 0
                val isOwnMine = state.plantedMines[cell] == viewerId
                val canPlaceMineHere = state.pendingMineSelect && SnakesLaddersEngine.canPlantMineAt(state, cell)
                val baseColor = when {
                    cell == SnakesLaddersEngine.BOARD_SIZE -> palette.goldAccent.copy(alpha = 0.36f)
                    cell == SnakesLaddersEngine.GUARDIAN_GATE_TILE -> Color(0xFFEA580C).copy(alpha = 0.38f)
                    isOwnMine -> Color(0xFFDC2626).copy(alpha = 0.30f)
                    cell in SnakesLaddersEngine.WARP_BRIDGES -> palette.bridgeColor.copy(alpha = 0.24f)
                    cell in SnakesLaddersEngine.LAVA_TRAPS -> palette.trapColor.copy(alpha = 0.24f)
                    cell in SnakesLaddersEngine.RELIC_SHRINES -> palette.relicColor.copy(alpha = 0.24f)
                    cell in SnakesLaddersEngine.SAFE_SANCTUARIES -> palette.safeColor.copy(alpha = 0.20f)
                    isLight -> palette.tileLight
                    else -> palette.tileDark
                }

                drawRect(
                    color = baseColor,
                    topLeft = Offset(left, top),
                    size = Size(cellW, cellH)
                )
                drawRect(
                    color = if (cell == SnakesLaddersEngine.GUARDIAN_GATE_TILE) {
                        Color(0xFFF97316).copy(alpha = 0.9f)
                    } else if (canPlaceMineHere) {
                        palette.trapColor.copy(alpha = 0.35f * pulseAlpha)
                    } else {
                        Color.White.copy(alpha = 0.07f)
                    },
                    topLeft = Offset(left, top),
                    size = Size(cellW, cellH),
                    style = Stroke(width = if (cell == SnakesLaddersEngine.GUARDIAN_GATE_TILE) 2.5f else 1f)
                )

                // Tile number
                tileTextPaint.color = android.graphics.Color.argb(175, 226, 232, 240)
                tileTextPaint.textSize = cellW * 0.21f
                drawContext.canvas.nativeCanvas.drawText(
                    "$cell",
                    left + cellW * 0.10f,
                    top + cellH * 0.27f,
                    tileTextPaint
                )

                // Tile Emblem (own hidden mines shown to owner; enemy mines stay secret!)
                val emblem = when {
                    cell == SnakesLaddersEngine.BOARD_SIZE -> "👑"
                    cell == SnakesLaddersEngine.GUARDIAN_GATE_TILE -> "🏰"
                    isOwnMine -> "💣"
                    cell in SnakesLaddersEngine.WARP_BRIDGES -> "🌉"
                    cell in SnakesLaddersEngine.LAVA_TRAPS -> "🔥"
                    cell in SnakesLaddersEngine.RELIC_SHRINES -> "💎"
                    cell in SnakesLaddersEngine.SAFE_SANCTUARIES -> "🛡️"
                    else -> null
                }
                if (emblem != null) {
                    glyphPaint.textSize = if (cell == SnakesLaddersEngine.BOARD_SIZE) cellW * 0.44f else cellW * 0.30f
                    glyphPaint.color = android.graphics.Color.WHITE
                    drawContext.canvas.nativeCanvas.drawText(
                        emblem,
                        left + cellW * 0.56f,
                        top + cellH * 0.74f,
                        glyphPaint
                    )
                }
            }
        }

        // 2. Draw Glowing Warp Bridge Arcs & Lava Trap Hazard Curves
        SnakesLaddersEngine.WARP_BRIDGES.forEach { (from, to) ->
            drawCurvedConnector(
                start = cellCenter(from),
                end = cellCenter(to),
                color = palette.bridgeColor.copy(alpha = 0.65f),
                strokeWidth = cellW * 0.08f,
                dashed = false
            )
        }
        SnakesLaddersEngine.LAVA_TRAPS.forEach { (from, to) ->
            drawCurvedConnector(
                start = cellCenter(from),
                end = cellCenter(to),
                color = palette.trapColor.copy(alpha = 0.55f),
                strokeWidth = cellW * 0.07f,
                dashed = true
            )
        }

        // 3. Highlight Legal Tactical Destinations during CHOOSE_MOVE
        if (state.phase == SnakesPhase.CHOOSE_MOVE && !state.currentPlayer.isBot) {
            selectedHeroMoves.forEach { move ->
                val targetCenter = cellCenter(move.landingPos)
                val isPrimary = move.dieOption == selectedDieOption
                val ringColor = when (move.tag) {
                    MoveTacticTag.THRONE -> palette.goldAccent
                    MoveTacticTag.CAPTURE -> Color(0xFFFF3366)
                    MoveTacticTag.BRIDGE -> palette.bridgeColor
                    MoveTacticTag.RELIC -> palette.relicColor
                    MoveTacticTag.TRAP -> Color(0xFFFF6B6B)
                    else -> Color(0xFF34D399)
                }
                val radius = cellW * (if (isPrimary) 0.43f else 0.36f)
                drawCircle(
                    color = ringColor.copy(alpha = if (isPrimary) 0.32f * pulseAlpha else 0.16f),
                    radius = radius,
                    center = targetCenter
                )
                drawCircle(
                    color = ringColor.copy(alpha = if (isPrimary) pulseAlpha else 0.72f),
                    radius = radius,
                    center = targetCenter,
                    style = Stroke(width = if (isPrimary) 4.2f else 2.4f)
                )
                // Draw tactical step badge
                glyphPaint.textSize = cellW * 0.24f
                glyphPaint.color = android.graphics.Color.WHITE
                drawContext.canvas.nativeCanvas.drawText(
                    "+${move.steps}",
                    targetCenter.x,
                    targetCenter.y + cellH * 0.08f,
                    glyphPaint
                )
            }
        }

        // 4. Draw All Active Heroes on the Board (grouping multiple tokens on same cell neatly)
        data class HeroOccupant(val player: SnakesPlayer, val heroIdx: Int, val pos: Int, val shielded: Boolean, val roman: String)
        val occupantsByCell = mutableMapOf<Int, MutableList<HeroOccupant>>()
        state.players.forEach { p ->
            p.heroes.forEach { h ->
                if (h.position in 1..SnakesLaddersEngine.BOARD_SIZE) {
                    occupantsByCell.getOrPut(h.position) { mutableListOf() }
                        .add(HeroOccupant(p, h.tokenIndex, h.position, h.isShielded, h.romanLabel))
                }
            }
        }

        occupantsByCell.forEach { (cell, list) ->
            val center = cellCenter(cell)
            val count = list.size
            val tokenR = cellW * (if (count == 1) 0.31f else 0.23f)
            list.forEachIndexed { i, occ ->
                val offset = if (count == 1) Offset.Zero else {
                    val angle = (2.0 * PI * i / count) - PI / 4.0
                    val spread = cellW * 0.19f
                    Offset((cos(angle) * spread).toFloat(), (sin(angle) * spread).toFloat())
                }
                val pos = center + offset
                val isSelectedOwn = occ.player.id == state.currentPlayer.id &&
                    occ.heroIdx == selectedHeroIndex &&
                    !occ.player.isBot
                val isSwapTarget = state.pendingSwapSelect &&
                    occ.player.id != state.currentPlayer.id &&
                    !occ.shielded &&
                    occ.pos < SnakesLaddersEngine.BOARD_SIZE

                // Selection or Swap reticle halo
                if (isSelectedOwn) {
                    drawCircle(
                        color = palette.goldAccent.copy(alpha = pulseAlpha),
                        radius = tokenR * 1.32f,
                        center = pos,
                        style = Stroke(width = 3.5f)
                    )
                }
                if (isSwapTarget) {
                    drawCircle(
                        color = palette.relicColor.copy(alpha = pulseAlpha),
                        radius = tokenR * 1.38f,
                        center = pos,
                        style = Stroke(width = 3.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                    )
                }

                // Aegis Shield aura
                if (occ.shielded) {
                    drawCircle(
                        color = Color(0xFF38BDF8).copy(alpha = 0.85f),
                        radius = tokenR * 1.18f,
                        center = pos,
                        style = Stroke(width = 3.0f)
                    )
                }

                // Drop shadow + 3D Hero medallion
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f),
                    radius = tokenR,
                    center = pos + Offset(2f, 3f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(occ.player.color).copy(alpha = 1f), Color(occ.player.color).copy(alpha = 0.72f)),
                        center = pos - Offset(tokenR * 0.25f, tokenR * 0.25f),
                        radius = tokenR * 1.2f
                    ),
                    radius = tokenR,
                    center = pos
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = tokenR,
                    center = pos,
                    style = Stroke(width = 2.0f)
                )

                // Hero Roman Numeral (I, II, III)
                glyphPaint.textSize = tokenR * 1.05f
                glyphPaint.color = android.graphics.Color.WHITE
                drawContext.canvas.nativeCanvas.drawText(
                    occ.roman,
                    pos.x,
                    pos.y + tokenR * 0.36f,
                    glyphPaint
                )
            }
        }
    }
}

private fun DrawScope.drawCurvedConnector(
    start: Offset,
    end: Offset,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean
) {
    val mid = Offset((start.x + end.x) / 2f, (start.y + end.y) / 2f)
    val dx = end.x - start.x
    val dy = end.y - start.y
    val control = Offset(mid.x - dy * 0.16f, mid.y + dx * 0.16f)
    val path = Path().apply {
        moveTo(start.x, start.y)
        quadraticTo(control.x, control.y, end.x, end.y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 10f)) else null
        )
    )
    drawCircle(color = color, radius = strokeWidth * 0.75f, center = end)
}
