package com.example.ui.screens.games

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import com.example.domain.games.BallPoolBotAi
import com.example.domain.games.BallPoolEngine
import com.example.domain.games.BallPoolState
import com.example.domain.games.GameSoundEffect
import com.example.domain.games.GameSoundEngine
import com.example.domain.games.PoolAimGuide
import com.example.domain.games.PoolBall
import com.example.domain.games.PoolBallGroup
import com.example.domain.games.PoolPhase
import com.example.domain.games.PoolTurn
import com.example.i18n.LanguageManager
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Luxury 8-Ball Pool 3D Screen — Fixed & Pro-Calibrated!
 *
 * Key upgrades:
 * - Non-scrolling full-viewport layout so vertical/diagonal drags NEVER get stolen by scroll!
 * - Direct Table Touch-to-Aim with exact raycasted Ghost Ball, Target Trajectory & Cue Deflection laser!
 * - Dedicated Pull-and-Release Cue Power Bar + Fine-Aim (-2°, -0.5°, +0.5°, +2°) micro-controls!
 * - Full interactive Ball-in-Hand placement (plus smart Bot Ball-in-Hand)!
 */
@Composable
fun BallPoolScreen(
    initialVsBot: Boolean = true,
    initialBotAccuracy: Int = 86,
    onRecordMatch: (outcome: GameMatchResult, score: Int, vsBot: Boolean, botAccuracy: Int) -> Unit = { _, _, _, _ -> },
    onExit: () -> Unit = {}
) {
    val gStrings by LanguageManager.gameStrings.collectAsStateWithLifecycle()
    val isBn = gStrings.isBn

    var vsBot by remember { mutableStateOf(initialVsBot) }
    var botAccuracy by remember { mutableIntStateOf(initialBotAccuracy.coerceIn(10, 100)) }
    var state by remember { mutableStateOf(BallPoolEngine.newGame(isVsBot = initialVsBot, botAccuracy = initialBotAccuracy)) }
    var matchSessionId by remember { mutableIntStateOf(0) }
    var matchRecorded by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }

    // Aiming angle (default straight up toward the rack = -PI/2)
    var aimAngleRad by remember { mutableFloatStateOf((-PI / 2.0).toFloat()) }
    // Current Cue Pull-Back Power (0f..1f)
    var pullPower by remember { mutableFloatStateOf(0f) }
    var isPullingCue by remember { mutableStateOf(false) }

    val isHumanTurn = state.phase != PoolPhase.GAME_OVER &&
        (state.turn == PoolTurn.PLAYER_1 || !state.isVsBot)

    // Auto-point cue at closest legal target ball when a new aiming turn starts
    LaunchedEffect(state.turn, state.phase, state.shotNumber) {
        if (state.phase == PoolPhase.AIMING && isHumanTurn) {
            pullPower = 0f
            isPullingCue = false
            val cue = state.balls.firstOrNull { it.isCue && !it.isPocketed }
            val legalTarget = if (state.isBreakShot) {
                state.balls.firstOrNull { it.number == 1 && !it.isPocketed }
            } else {
                state.balls.filter { BallPoolEngine.isBallLegalTarget(state, it) }
                    .minByOrNull { b ->
                        val dx = b.x - (cue?.x ?: 0f)
                        val dy = b.y - (cue?.y ?: 0f)
                        dx * dx + dy * dy
                    }
            }
            if (cue != null && legalTarget != null) {
                aimAngleRad = atan2(legalTarget.y - cue.y, legalTarget.x - cue.x)
            }
        }
    }

    // 60fps Billiard Physics Loop (with safety cap so MOVING can never stall)
    LaunchedEffect(state.phase, matchSessionId) {
        if (state.phase != PoolPhase.MOVING) return@LaunchedEffect
        var lastNanos = 0L
        var safetyFrames = 0
        var prevPocketCount = state.balls.count { it.isPocketed }
        while (state.phase == PoolPhase.MOVING && safetyFrames < 900) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f
                else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.004f, 0.030f)
                lastNanos = frameNanos
                val next = BallPoolEngine.updatePhysics(state, dt)
                val nowPocketCount = next.balls.count { it.isPocketed }
                if (nowPocketCount > prevPocketCount) {
                    prevPocketCount = nowPocketCount
                    GameSoundEngine.play(GameSoundEffect.SPECIAL)
                }
                state = next
                safetyFrames++
            }
        }
    }

    // Smart Bot Turn (handles both BALL_IN_HAND placement and AIMING shot)
    LaunchedEffect(state.turn, state.phase, state.shotNumber, matchSessionId) {
        if (!state.isVsBot || state.turn != PoolTurn.PLAYER_2) return@LaunchedEffect
        if (state.phase == PoolPhase.BALL_IN_HAND) {
            delay(600L)
            val (bx, by) = BallPoolBotAi.chooseBallInHandSpot(state)
            state = BallPoolEngine.placeCueBall(state, bx, by)
        } else if (state.phase == PoolPhase.AIMING) {
            delay(650L)
            val shot = BallPoolBotAi.computeBotShot(state, botAccuracy)
            aimAngleRad = shot.angleRad
            // Brief visual pull-back cue animation before Bot strikes
            pullPower = shot.powerFraction
            delay(320L)
            pullPower = 0f
            GameSoundEngine.play(GameSoundEffect.MOVE)
            state = BallPoolEngine.shootByAngleAndPower(state, shot.angleRad, shot.powerFraction)
        }
    }

    // Record match result once on GAME_OVER
    LaunchedEffect(state.phase, state.winner) {
        if (state.phase == PoolPhase.GAME_OVER && !matchRecorded) {
            matchRecorded = true
            val outcome = when (state.winner) {
                PoolTurn.PLAYER_1 -> GameMatchResult.WIN
                PoolTurn.PLAYER_2 -> GameMatchResult.LOSS
                null -> GameMatchResult.DRAW
            }
            GameSoundEngine.play(if (outcome == GameMatchResult.WIN) GameSoundEffect.WIN else GameSoundEffect.CHECK)
            val score = (state.player1Pocketed * 25 + if (outcome == GameMatchResult.WIN) 120 else 20)
            onRecordMatch(outcome, score, vsBot, botAccuracy)
        }
    }

    fun restartGame(newVsBot: Boolean = vsBot) {
        vsBot = newVsBot
        matchRecorded = false
        matchSessionId++
        pullPower = 0f
        isPullingCue = false
        aimAngleRad = (-PI / 2.0).toFloat()
        state = BallPoolEngine.newGame(isVsBot = newVsBot, botAccuracy = botAccuracy)
    }

    fun executeStrike(powerFrac: Float) {
        if (!isHumanTurn || state.phase != PoolPhase.AIMING) return
        val clamped = powerFrac.coerceIn(0.10f, 1.0f)
        pullPower = 0f
        isPullingCue = false
        GameSoundEngine.play(GameSoundEffect.MOVE)
        state = BallPoolEngine.shootByAngleAndPower(state, aimAngleRad, clamped)
    }

    if (showRules) {
        GameRulesModalSheet(gameId = ArenaGameId.BALL_POOL, onDismiss = { showRules = false })
    }

    val aimGuide = remember(state, aimAngleRad) {
        if (state.phase == PoolPhase.AIMING) {
            BallPoolEngine.computeAimGuide(state, aimAngleRad)
        } else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A121C), Color(0xFF0D1E2E), Color(0xFF07111A))
                )
            )
            .padding(horizontal = 3.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // ---- 1. COMPACT TOP HEADER ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(
                    onClick = onExit,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("pool_back_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = if (isBn) "ফিরে যান" else "Back",
                        tint = Color(0xFFF5C76A)
                    )
                }
                Column {
                    Text(
                        text = if (isBn) "🎱 ৮-বল পুল 3D" else "🎱 8-Ball Pool 3D",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFF5C76A)
                    )
                    Text(
                        text = state.statusMessage,
                        fontSize = 11.sp,
                        color = Color(0xFFCBD5E1),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (vsBot) Color(0xFFF5C76A).copy(alpha = 0.2f) else Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color(0xFFF5C76A).copy(alpha = 0.45f)),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clickable { restartGame(!vsBot) }
                        .testTag("pool_mode_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.SmartToy, contentDescription = null, tint = Color(0xFFF5C76A), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (vsBot) "Bot $botAccuracy%" else "2P",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFF5C76A)
                        )
                    }
                }
                IconButton(onClick = { showRules = true }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Rules", tint = Color.White)
                }
                IconButton(
                    onClick = { restartGame() },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("pool_restart_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Restart", tint = Color.White)
                }
            }
        }

        // ---- 2. COMPACT SCOREBOARD BAR ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PoolPlayerBanner(
                name = if (isBn) "আপনি" else "You",
                group = state.player1Group,
                pocketed = state.player1Pocketed,
                isTurn = state.turn == PoolTurn.PLAYER_1 && state.phase != PoolPhase.GAME_OVER,
                accent = Color(0xFF10B981),
                modifier = Modifier.weight(1f)
            )
            PoolPlayerBanner(
                name = if (state.isVsBot) (if (isBn) "বট" else "Pool Bot") else (if (isBn) "প্লেয়ার ২" else "Player 2"),
                group = state.player2Group,
                pocketed = state.player2Pocketed,
                isTurn = state.turn == PoolTurn.PLAYER_2 && state.phase != PoolPhase.GAME_OVER,
                accent = Color(0xFF38BDF8),
                modifier = Modifier.weight(1f)
            )
        }

        // ---- 3. LUXURY PRO BILLIARD TABLE (MAXIMIZED EDGE-TO-EDGE) ----
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val tableAspect = 0.62f
            val tableModifier = if (maxWidth / maxHeight > tableAspect) {
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(tableAspect)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(tableAspect)
            }

            Box(
                modifier = tableModifier
                    .clip(RoundedCornerShape(16.dp))
                    .testTag("pool_table_canvas")
            ) {
                PoolTableCanvas(
                    state = state,
                    aimGuide = aimGuide,
                    aimAngleRad = aimAngleRad,
                    pullPower = pullPower,
                    isHumanTurn = isHumanTurn,
                    onAimAngleChanged = { newAngle -> aimAngleRad = newAngle },
                    onPreviewBallInHand = { wx, wy ->
                        state = BallPoolEngine.previewCueBallPosition(state, wx, wy)
                    }
                )

                // Victory Overlay inside table area when match ends
                if (state.phase == PoolPhase.GAME_OVER && state.winner != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF0F172A),
                            border = BorderStroke(2.dp, Color(0xFFF5C76A)),
                            modifier = Modifier.padding(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Default.EmojiEvents,
                                    contentDescription = null,
                                    tint = Color(0xFFF5C76A),
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = if (state.winner == PoolTurn.PLAYER_1) {
                                        if (isBn) "🏆 আপনি জিতেছেন!" else "🏆 Victory!"
                                    } else {
                                        if (isBn) "প্রতিপক্ষ জিতেছে" else "Match Over"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFFF5C76A)
                                )
                                Text(
                                    text = state.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = { restartGame() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFF5C76A),
                                            contentColor = Color(0xFF0A0F1D)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text(if (isBn) "আবার খেলুন" else "Rematch", fontWeight = FontWeight.ExtraBold)
                                    }
                                    OutlinedButton(
                                        onClick = onExit,
                                        border = BorderStroke(1.dp, Color(0xFFF5C76A)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text(if (isBn) "বের হন" else "Exit", color = Color(0xFFF5C76A), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- 4. PRO CUE CONTROL DECK (FINE AIM + PULL-AND-RELEASE POWER BAR) ----
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF111C2D),
            border = BorderStroke(1.2.dp, Color(0xFFF5C76A).copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.phase == PoolPhase.BALL_IN_HAND && isHumanTurn) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "⚪ বল-ইন-হ্যান্ড মোড" else "⚪ Ball-in-Hand",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            color = Color(0xFF34D399)
                        )
                        Text(
                            text = if (isBn) "টেবিলের যেকোনো জায়গায় ড্র্যাগ করে সাদা বল বসিয়ে কনফার্ম করুন" else "Drag cue ball anywhere on felt, then tap Confirm",
                            fontSize = 11.sp,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val cue = state.balls.firstOrNull { it.isCue }
                            if (cue != null) {
                                GameSoundEngine.play(GameSoundEffect.DICE_TICK)
                                state = BallPoolEngine.placeCueBall(state, cue.x, cue.y)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF10B981),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pool_confirm_ball_in_hand")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isBn) "বসান" else "Confirm", fontWeight = FontWeight.ExtraBold)
                    }
                }
            } else {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Row A: Fine-Aim micro-adjust buttons + Target legality indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FineAimChip("-2°", enabled = isHumanTurn && state.phase == PoolPhase.AIMING) {
                            aimAngleRad -= (2.0 * PI / 180.0).toFloat()
                        }
                        FineAimChip("-0.5°", enabled = isHumanTurn && state.phase == PoolPhase.AIMING) {
                            aimAngleRad -= (0.5 * PI / 180.0).toFloat()
                        }

                        val targetHint = when {
                            state.phase == PoolPhase.MOVING -> if (isBn) "বল ঘুরছে..." else "Balls rolling..."
                            !isHumanTurn -> if (isBn) "🤖 বটের শট..." else "🤖 Bot aiming..."
                            aimGuide?.hitBallNumber != null -> {
                                val num = aimGuide.hitBallNumber
                                if (aimGuide.isLegalTarget) {
                                    if (isBn) "🎯 টার্গেট #$num" else "🎯 Target #$num"
                                } else {
                                    if (isBn) "⚠️ ভুল বল #$num!" else "⚠️ Wrong #$num!"
                                }
                            }
                            else -> if (isBn) "টেবিলে ট্যাপ/ড্র্যাগ করে এম করুন" else "Drag table to aim"
                        }
                        Text(
                            text = targetHint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (aimGuide?.hitBallNumber != null && !aimGuide.isLegalTarget) Color(0xFFF87171) else Color(0xFFFDE68A),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        FineAimChip("+0.5°", enabled = isHumanTurn && state.phase == PoolPhase.AIMING) {
                            aimAngleRad += (0.5 * PI / 180.0).toFloat()
                        }
                        FineAimChip("+2°", enabled = isHumanTurn && state.phase == PoolPhase.AIMING) {
                            aimAngleRad += (2.0 * PI / 180.0).toFloat()
                        }
                    }

                    // Row B: Pro Pull-and-Release Cue Power Bar + Quick Strike button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CuePowerPullBar(
                            power = pullPower,
                            enabled = isHumanTurn && state.phase == PoolPhase.AIMING,
                            isBn = isBn,
                            onPowerChange = { p ->
                                isPullingCue = true
                                pullPower = p
                            },
                            onRelease = { finalPower ->
                                isPullingCue = false
                                if (finalPower >= 0.08f) {
                                    executeStrike(finalPower)
                                } else {
                                    pullPower = 0f
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pool_cue_power_bar")
                        )

                        Button(
                            onClick = { executeStrike(if (pullPower >= 0.10f) pullPower else 0.72f) },
                            enabled = isHumanTurn && state.phase == PoolPhase.AIMING,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFF5C76A),
                                contentColor = Color(0xFF0A0F1D)
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("pool_strike_button")
                        ) {
                            Text(
                                text = if (isBn) "শট" else "STRIKE",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FineAimChip(label: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (enabled) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.03f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (enabled) 0.25f else 0.08f)),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
            )
        }
    }
}

/**
 * Interactive Horizontal Pull-and-Release Cue Power Bar.
 * Slide right to charge power (0% -> 100%) and release your finger to strike!
 * Slide back to <8% before releasing to safely cancel your shot.
 */
@Composable
private fun CuePowerPullBar(
    power: Float,
    enabled: Boolean,
    isBn: Boolean,
    onPowerChange: (Float) -> Unit,
    onRelease: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var latestPower by remember { mutableFloatStateOf(power) }
    latestPower = power

    val pct = (power * 100f).toInt().coerceIn(0, 100)
    val barColor = when {
        power < 0.38f -> Color(0xFF10B981)
        power < 0.72f -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A1220))
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val initial = (down.position.x / w).coerceIn(0f, 1f)
                    latestPower = initial
                    onPowerChange(initial)

                    drag(down.id) { change ->
                        change.consume()
                        val p = (change.position.x / w).coerceIn(0f, 1f)
                        latestPower = p
                        onPowerChange(p)
                    }
                    onRelease(latestPower)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Fill meter
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(power.coerceIn(0f, 1f))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF059669), barColor)
                    )
                )
        )
        // Outer border
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Transparent)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (pct > 0) {
                    if (pct < 8) (if (isBn) "বাতিল করতে ছাড়ুন" else "Release to Cancel")
                    else (if (isBn) "কিউ পাওয়ার: $pct% — ছাড়লেই শট!" else "CUE POWER $pct% — RELEASE TO SHOOT!")
                } else {
                    if (isBn) "👉 ডানে টেনে ছেড়ে শট দিন" else "👉 Slide Right & Release to Shoot"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1
            )
            Text(
                text = "$pct%",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (pct >= 8) Color.White else Color(0xFFF5C76A)
            )
        }
    }
}

@Composable
private fun PoolPlayerBanner(
    name: String,
    group: PoolBallGroup,
    pocketed: Int,
    isTurn: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val groupLabel = when (group) {
        PoolBallGroup.OPEN -> "Open"
        PoolBallGroup.SOLIDS -> "Solids 1–7"
        PoolBallGroup.STRIPES -> "Stripes 9–15"
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isTurn) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(if (isTurn) 1.8.dp else 1.dp, if (isTurn) Color(0xFFF5C76A) else Color.White.copy(alpha = 0.14f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (isTurn) Color(0xFFF5C76A) else accent.copy(alpha = 0.6f))
                )
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(name, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
                    Text(groupLabel, fontSize = 10.sp, color = Color(0xFFCBD5E1))
                }
            }
            Text(
                text = "$pocketed/7",
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFF5C76A)
            )
        }
    }
}

@Composable
private fun PoolTableCanvas(
    state: BallPoolState,
    aimGuide: PoolAimGuide?,
    aimAngleRad: Float,
    pullPower: Float,
    isHumanTurn: Boolean,
    onAimAngleChanged: (Float) -> Unit,
    onPreviewBallInHand: (Float, Float) -> Unit
) {
    val numberPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = android.graphics.Color.BLACK
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(isHumanTurn, state.phase, state.shotNumber) {
                if (!isHumanTurn) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val rail = w * 0.044f
                    val feltW = (w - rail * 2f).coerceAtLeast(1f)
                    val feltH = (h - rail * 2f).coerceAtLeast(1f)
                    val scaleX = (feltW / 2f) / BallPoolEngine.TABLE_HALF_W
                    val scaleY = (feltH / 2f) / BallPoolEngine.TABLE_HALF_H

                    fun screenToWorld(pt: Offset): Pair<Float, Float> =
                        ((pt.x - w / 2f) / scaleX) to ((pt.y - h / 2f) / scaleY)

                    fun handleTouchPoint(pt: Offset) {
                        val (wx, wy) = screenToWorld(pt)
                        if (state.phase == PoolPhase.BALL_IN_HAND) {
                            onPreviewBallInHand(wx, wy)
                        } else if (state.phase == PoolPhase.AIMING) {
                            val cue = state.balls.firstOrNull { it.isCue && !it.isPocketed } ?: return
                            val dx = wx - cue.x
                            val dy = wy - cue.y
                            if (dx * dx + dy * dy > 0.002f) {
                                onAimAngleChanged(atan2(dy, dx))
                            }
                        }
                    }

                    handleTouchPoint(down.position)
                    drag(down.id) { change ->
                        change.consume()
                        handleTouchPoint(change.position)
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val rail = w * 0.044f
        val feltW = w - rail * 2f
        val feltH = h - rail * 2f
        val scaleX = (feltW / 2f) / BallPoolEngine.TABLE_HALF_W
        val scaleY = (feltH / 2f) / BallPoolEngine.TABLE_HALF_H
        val ballScale = minOf(scaleX, scaleY)

        fun toScreen(wx: Float, wy: Float): Offset =
            Offset(w / 2f + wx * scaleX, h / 2f + wy * scaleY)

        // 1. Luxury Mahogany Frame with Golden Corner Accents
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(Color(0xFF5C2D14), Color(0xFF3E1C0B), Color(0xFF5A2B12))
            ),
            cornerRadius = CornerRadius(32f, 32f)
        )
        drawRoundRect(
            color = Color(0xFFD99A3B).copy(alpha = 0.65f),
            cornerRadius = CornerRadius(32f, 32f),
            style = Stroke(width = 4f)
        )

        // 2. Tournament Emerald Felt Cloth with subtle radial spotlight
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF108558), Color(0xFF0A6642), Color(0xFF074C31)),
                center = Offset(w / 2f, h / 2f),
                radius = h * 0.68f
            ),
            topLeft = Offset(rail, rail),
            size = Size(feltW, feltH),
            cornerRadius = CornerRadius(14f, 14f)
        )

        // Inner cushion bevel border
        drawRoundRect(
            color = Color(0xFF04301F),
            topLeft = Offset(rail, rail),
            size = Size(feltW, feltH),
            cornerRadius = CornerRadius(14f, 14f),
            style = Stroke(width = 5f)
        )

        // Head String (kitchen line) & Foot Spot
        val kitchenY = toScreen(0f, 0.88f).y
        drawLine(
            color = Color.White.copy(alpha = 0.16f),
            start = Offset(rail + 8f, kitchenY),
            end = Offset(w - rail - 8f, kitchenY),
            strokeWidth = 2f
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.25f),
            radius = 5f,
            center = toScreen(0f, -0.38f)
        )

        // Rail Diamond Sights
        val sideDotsY = listOf(-0.79f, 0.79f)
        sideDotsY.forEach { wy ->
            val sy = toScreen(0f, wy).y
            drawCircle(Color(0xFFF5C76A), radius = 3.5f, center = Offset(rail * 0.5f, sy))
            drawCircle(Color(0xFFF5C76A), radius = 3.5f, center = Offset(w - rail * 0.5f, sy))
        }

        // 3. 6 Leather-Trimmed Pockets
        BallPoolEngine.POCKETS.forEach { p ->
            val pc = toScreen(p.x, p.y)
            val pr = p.radius * ballScale
            drawCircle(color = Color(0xFF92400E).copy(alpha = 0.55f), radius = pr * 1.18f, center = pc)
            drawCircle(color = Color(0xFF06090F), radius = pr, center = pc)
        }

        // 4. Pro Raycasted Aim Guide (Ghost Ball + Target Trajectory + Cue Deflection)
        if (aimGuide != null && state.phase == PoolPhase.AIMING) {
            val cuePos = toScreen(aimGuide.cueX, aimGuide.cueY)
            val ghostPos = toScreen(aimGuide.ghostX, aimGuide.ghostY)
            val guideColor = if (aimGuide.isLegalTarget) Color(0xFF34D399) else Color(0xFFF87171)

            // Main Cue-to-Ghost laser line
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = cuePos,
                end = ghostPos,
                strokeWidth = 3.2f,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))
            )

            // Ghost Ball Contact Circle
            drawCircle(
                color = guideColor.copy(alpha = 0.22f),
                radius = BallPoolEngine.BALL_RADIUS * ballScale,
                center = ghostPos
            )
            drawCircle(
                color = guideColor.copy(alpha = 0.92f),
                radius = BallPoolEngine.BALL_RADIUS * ballScale,
                center = ghostPos,
                style = Stroke(width = 2.6f)
            )

            // Object Ball Trajectory Line (or Cushion Rebound)
            if (aimGuide.targetLineEndX != null && aimGuide.targetLineEndY != null) {
                val hitBall = aimGuide.hitBallNumber?.let { num ->
                    state.balls.firstOrNull { it.number == num && !it.isPocketed }
                }
                val startPt = if (hitBall != null) toScreen(hitBall.x, hitBall.y) else ghostPos
                val endPt = toScreen(aimGuide.targetLineEndX, aimGuide.targetLineEndY)
                drawLine(
                    color = guideColor,
                    start = startPt,
                    end = endPt,
                    strokeWidth = 4.2f,
                    cap = StrokeCap.Round
                )
            }

            // Cue Ball Post-Impact Deflection Vector
            if (aimGuide.cueDeflectEndX != null && aimGuide.cueDeflectEndY != null) {
                drawLine(
                    color = Color(0xFFFDE68A).copy(alpha = 0.65f),
                    start = ghostPos,
                    end = toScreen(aimGuide.cueDeflectEndX, aimGuide.cueDeflectEndY),
                    strokeWidth = 2.4f,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
            }
        }

        // 5. Render All 16 Billiard Balls with 3D Gloss, Stripes & Numbers
        state.balls.forEach { ball ->
            if (ball.isPocketed || ball.animScale <= 0.05f) return@forEach
            val pos = toScreen(ball.x, ball.y)
            val r = ball.radius * ballScale * ball.animScale

            // Ball-in-Hand halo around Cue Ball
            if (ball.isCue && state.phase == PoolPhase.BALL_IN_HAND) {
                drawCircle(
                    color = Color(0xFF34D399).copy(alpha = 0.35f),
                    radius = r * 1.75f,
                    center = pos
                )
                drawCircle(
                    color = Color(0xFF34D399),
                    radius = r * 1.75f,
                    center = pos,
                    style = Stroke(width = 3f)
                )
            }

            drawPoolBall3D(ball = ball, center = pos, radius = r, numberPaint = numberPaint)
        }

        // 6. Render 3D Wooden Cue Stick Behind Cue Ball (pulls back dynamically with pullPower!)
        val cue = state.balls.firstOrNull { it.isCue && !it.isPocketed }
        if (cue != null && state.phase == PoolPhase.AIMING) {
            val cuePos = toScreen(cue.x, cue.y)
            val backDirX = -cos(aimAngleRad)
            val backDirY = -sin(aimAngleRad)
            val pullbackPx = (BallPoolEngine.BALL_RADIUS * ballScale * 1.45f) + pullPower * (w * 0.24f)
            val stickLenPx = w * 0.62f

            val tipPos = Offset(cuePos.x + backDirX * pullbackPx, cuePos.y + backDirY * pullbackPx)
            val midPos = Offset(cuePos.x + backDirX * (pullbackPx + stickLenPx * 0.45f), cuePos.y + backDirY * (pullbackPx + stickLenPx * 0.45f))
            val buttPos = Offset(cuePos.x + backDirX * (pullbackPx + stickLenPx), cuePos.y + backDirY * (pullbackPx + stickLenPx))

            // Cue shadow
            drawLine(
                color = Color.Black.copy(alpha = 0.38f),
                start = tipPos + Offset(3f, 5f),
                end = buttPos + Offset(3f, 5f),
                strokeWidth = 9f,
                cap = StrokeCap.Round
            )
            // Maple shaft
            drawLine(
                color = Color(0xFFF3D5A5),
                start = tipPos,
                end = midPos,
                strokeWidth = 6.5f,
                cap = StrokeCap.Round
            )
            // Walnut handle wrap
            drawLine(
                color = Color(0xFF5C2812),
                start = midPos,
                end = buttPos,
                strokeWidth = 9.5f,
                cap = StrokeCap.Round
            )
            // Blue chalked cue tip
            drawCircle(color = Color(0xFF38BDF8), radius = 3.8f, center = tipPos)
        }
    }
}

private fun DrawScope.drawPoolBall3D(
    ball: PoolBall,
    center: Offset,
    radius: Float,
    numberPaint: Paint
) {
    val baseColor = when (ball.number) {
        0 -> Color(0xFFF8FAFC)
        8 -> Color(0xFF111827)
        1, 9 -> Color(0xFFFACC15)
        2, 10 -> Color(0xFF2563EB)
        3, 11 -> Color(0xFFDC2626)
        4, 12 -> Color(0xFF7C3AED)
        5, 13 -> Color(0xFFF97316)
        6, 14 -> Color(0xFF16A34A)
        else -> Color(0xFF991B1B)
    }

    // Soft table drop shadow
    drawCircle(
        color = Color.Black.copy(alpha = 0.42f),
        radius = radius,
        center = center + Offset(radius * 0.18f, radius * 0.24f)
    )

    if (ball.isStripe) {
        drawCircle(color = Color(0xFFF8FAFC), radius = radius, center = center)
        drawRect(
            color = baseColor,
            topLeft = Offset(center.x - radius * 0.88f, center.y - radius * 0.48f),
            size = Size(radius * 1.76f, radius * 0.96f)
        )
        // Re-clip edge ring cleanly
        drawCircle(color = Color(0xFFF8FAFC), radius = radius * 0.96f, center = center, style = Stroke(width = radius * 0.14f))
    } else {
        drawCircle(color = baseColor, radius = radius, center = center)
    }

    // White number medallion for object balls
    if (!ball.isCue) {
        drawCircle(color = Color.White, radius = radius * 0.46f, center = center)
        numberPaint.textSize = radius * 0.68f
        drawContext.canvas.nativeCanvas.drawText(
            "${ball.number}",
            center.x,
            center.y + radius * 0.24f,
            numberPaint
        )
    } else {
        // Subtle red dot on cue ball
        drawCircle(color = Color(0xFFEF4444).copy(alpha = 0.7f), radius = radius * 0.16f, center = center + Offset(radius * 0.22f, -radius * 0.18f))
    }

    // Glossy specular highlight
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
            center = center - Offset(radius * 0.30f, radius * 0.32f),
            radius = radius * 0.52f
        ),
        radius = radius,
        center = center
    )

    // Crisp dark rim
    drawCircle(
        color = Color.Black.copy(alpha = 0.35f),
        radius = radius,
        center = center,
        style = Stroke(width = 1.6f)
    )
}
