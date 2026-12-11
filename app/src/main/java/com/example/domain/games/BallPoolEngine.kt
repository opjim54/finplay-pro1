package com.example.domain.games

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure Kotlin 2D Physics & Rules Engine for 8-Ball Pool 3D.
 *
 * Upgraded with:
 * - Adaptive 8..20 sub-step collision solver (mathematically prevents tunneling at max break power)
 * - Pocket funnel capture + hard cushion containment (balls can never escape off-table or freeze MOVING)
 * - Exact raycasted Pro Aim Guide (Ghost Ball, Object-Ball trajectory, Cue deflection & cushion bounce)
 * - Smart Bot AI with line-of-sight checking and automatic Ball-in-Hand placement
 */

enum class PoolBallGroup {
    OPEN,
    SOLIDS,  // 1..7
    STRIPES  // 9..15
}

enum class PoolTurn {
    PLAYER_1,
    PLAYER_2
}

enum class PoolPhase {
    AIMING,
    MOVING,
    BALL_IN_HAND,
    GAME_OVER
}

data class PoolBall(
    val number: Int, // 0 = Cue, 1..7 = Solids, 8 = Eight-Ball, 9..15 = Stripes
    val x: Float,
    val y: Float,
    val vx: Float = 0f,
    val vy: Float = 0f,
    val radius: Float = BallPoolEngine.BALL_RADIUS,
    val isPocketed: Boolean = false,
    val animScale: Float = 1f
) {
    val isCue: Boolean get() = number == 0
    val isEight: Boolean get() = number == 8
    val isSolid: Boolean get() = number in 1..7
    val isStripe: Boolean get() = number in 9..15
}

data class PoolPocket(
    val x: Float,
    val y: Float,
    val radius: Float = BallPoolEngine.POCKET_RADIUS
)

data class PoolAimGuide(
    val cueX: Float,
    val cueY: Float,
    val ghostX: Float,
    val ghostY: Float,
    val hitBallNumber: Int?,          // null if hitting a cushion directly
    val isLegalTarget: Boolean,       // green/gold vs red foul warning
    val targetLineEndX: Float?,       // predicted direction of hit object ball (or cushion rebound)
    val targetLineEndY: Float?,
    val cueDeflectEndX: Float?,       // predicted post-impact cue ball deflection
    val cueDeflectEndY: Float?
)

data class BallPoolState(
    val balls: List<PoolBall>,
    val turn: PoolTurn = PoolTurn.PLAYER_1,
    val phase: PoolPhase = PoolPhase.AIMING,
    val player1Group: PoolBallGroup = PoolBallGroup.OPEN,
    val player2Group: PoolBallGroup = PoolBallGroup.OPEN,
    val player1Pocketed: Int = 0,
    val player2Pocketed: Int = 0,
    val pocketedThisShot: List<Int> = emptyList(),
    val isVsBot: Boolean = true,
    val botAccuracy: Int = 72,
    val winner: PoolTurn? = null,
    val statusMessage: String = "Break shot! Aim on table, then pull the Cue Power bar.",
    val shotNumber: Int = 0,
    val isBreakShot: Boolean = true,
    val lastShotWasFoul: Boolean = false
) {
    val currentGroup: PoolBallGroup
        get() = if (turn == PoolTurn.PLAYER_1) player1Group else player2Group
}

object BallPoolEngine {
    const val TABLE_HALF_W = 0.90f
    const val TABLE_HALF_H = 1.58f
    const val BALL_RADIUS = 0.068f
    // Tighter pro tournament pockets for genuine shot-making challenge
    const val POCKET_RADIUS = 0.106f
    const val POCKET_CAPTURE_MULT = 1.04f

    const val FRICTION = 0.986f
    const val RESTITUTION = 0.88f
    const val WALL_RESTITUTION = 0.82f
    const val STOP_THRESHOLD = 0.0008f
    const val MAX_SHOT_POWER = 0.135f
    const val MIN_SHOT_POWER = 0.012f

    val POCKETS = listOf(
        PoolPocket(-TABLE_HALF_W, -TABLE_HALF_H, POCKET_RADIUS),
        PoolPocket(TABLE_HALF_W, -TABLE_HALF_H, POCKET_RADIUS),
        PoolPocket(-TABLE_HALF_W - 0.015f, 0f, POCKET_RADIUS * 1.02f),
        PoolPocket(TABLE_HALF_W + 0.015f, 0f, POCKET_RADIUS * 1.02f),
        PoolPocket(-TABLE_HALF_W, TABLE_HALF_H, POCKET_RADIUS),
        PoolPocket(TABLE_HALF_W, TABLE_HALF_H, POCKET_RADIUS)
    )

    fun newGame(isVsBot: Boolean = true, botAccuracy: Int = 86): BallPoolState {
        return BallPoolState(
            balls = createStandardRack(),
            turn = PoolTurn.PLAYER_1,
            phase = PoolPhase.AIMING,
            isVsBot = isVsBot,
            botAccuracy = botAccuracy.coerceIn(10, 100),
            statusMessage = "Pro Table • Tight pockets! Aim on table & pull Cue Power bar."
        )
    }

    private fun createStandardRack(): List<PoolBall> {
        val list = mutableListOf<PoolBall>()
        // Cue ball in lower kitchen
        list.add(PoolBall(number = 0, x = 0f, y = 0.88f))

        // Standard 15-ball triangle centered around upper foot spot (0f, -0.60f)
        val order = listOf(
            1,
            9, 2,
            3, 8, 10,
            11, 4, 12, 5,
            6, 13, 7, 14, 15
        )
        val spacing = BALL_RADIUS * 2.04f
        val rowDy = spacing * 0.8660254f
        val apexY = -0.38f

        var idx = 0
        for (row in 0 until 5) {
            val cols = row + 1
            val y = apexY - row * rowDy
            val startX = -((cols - 1) * spacing) / 2f
            for (c in 0 until cols) {
                val num = order[idx++]
                list.add(PoolBall(number = num, x = startX + c * spacing, y = y))
            }
        }
        return list
    }

    fun isBallLegalTarget(state: BallPoolState, ball: PoolBall): Boolean {
        if (ball.isPocketed || ball.isCue) return false
        val grp = state.currentGroup
        return when (grp) {
            PoolBallGroup.OPEN -> !ball.isEight
            PoolBallGroup.SOLIDS -> {
                val solidsLeft = state.balls.any { it.isSolid && !it.isPocketed }
                if (solidsLeft) ball.isSolid else ball.isEight
            }
            PoolBallGroup.STRIPES -> {
                val stripesLeft = state.balls.any { it.isStripe && !it.isPocketed }
                if (stripesLeft) ball.isStripe else ball.isEight
            }
        }
    }

    /**
     * Computes exact raycasted Ghost Ball position, target ball trajectory, and cue deflection
     * for the given aim angle (radians, 0 = +X, -PI/2 = up towards rack).
     */
    fun computeAimGuide(state: BallPoolState, aimAngleRad: Float): PoolAimGuide? {
        val cue = state.balls.firstOrNull { it.isCue && !it.isPocketed } ?: return null
        val dx = cos(aimAngleRad)
        val dy = sin(aimAngleRad)

        val minX = -TABLE_HALF_W + BALL_RADIUS
        val maxX = TABLE_HALF_W - BALL_RADIUS
        val minY = -TABLE_HALF_H + BALL_RADIUS
        val maxY = TABLE_HALF_H - BALL_RADIUS

        // 1. Closest rail intersection
        var tWall = Float.MAX_VALUE
        var hitVerticalWall = false
        if (dx > 1e-5f) {
            val t = (maxX - cue.x) / dx
            if (t > 0f && t < tWall) {
                tWall = t
                hitVerticalWall = true
            }
        } else if (dx < -1e-5f) {
            val t = (minX - cue.x) / dx
            if (t > 0f && t < tWall) {
                tWall = t
                hitVerticalWall = true
            }
        }
        if (dy > 1e-5f) {
            val t = (maxY - cue.y) / dy
            if (t > 0f && t < tWall) {
                tWall = t
                hitVerticalWall = false
            }
        } else if (dy < -1e-5f) {
            val t = (minY - cue.y) / dy
            if (t > 0f && t < tWall) {
                tWall = t
                hitVerticalWall = false
            }
        }
        if (tWall == Float.MAX_VALUE) tWall = 1.0f

        // 2. Closest object-ball sweep intersection (radius = 2 * BALL_RADIUS)
        val combinedR = BALL_RADIUS * 2.0f
        val combinedRSq = combinedR * combinedR
        var bestT = tWall
        var hitBall: PoolBall? = null

        for (b in state.balls) {
            if (b.isCue || b.isPocketed) continue
            val ocx = b.x - cue.x
            val ocy = b.y - cue.y
            val proj = ocx * dx + ocy * dy
            if (proj <= 0f) continue
            val distSq = ocx * ocx + ocy * ocy
            val perpSq = distSq - proj * proj
            if (perpSq < combinedRSq) {
                val thc = sqrt((combinedRSq - perpSq).coerceAtLeast(0f))
                val tHit = (proj - thc).coerceAtLeast(0f)
                if (tHit < bestT) {
                    bestT = tHit
                    hitBall = b
                }
            }
        }

        val ghostX = cue.x + dx * bestT
        val ghostY = cue.y + dy * bestT

        return if (hitBall != null) {
            val nx = (hitBall.x - ghostX) / combinedR
            val ny = (hitBall.y - ghostY) / combinedR
            // Shorter Pro guideline so long pots require genuine cut-angle skill
            val targetLen = 0.28f
            val targetEndX = (hitBall.x + nx * targetLen).coerceIn(-TABLE_HALF_W, TABLE_HALF_W)
            val targetEndY = (hitBall.y + ny * targetLen).coerceIn(-TABLE_HALF_H, TABLE_HALF_H)

            // Tangent deflection of cue ball after elastic impact
            val dot = dx * nx + dy * ny
            val tx = dx - dot * nx
            val ty = dy - dot * ny
            val tMag = hypot(tx, ty)
            val deflectLen = 0.18f * tMag.coerceIn(0f, 1f)
            val deflectEndX = if (tMag > 0.05f) ghostX + (tx / tMag) * deflectLen else null
            val deflectEndY = if (tMag > 0.05f) ghostY + (ty / tMag) * deflectLen else null

            PoolAimGuide(
                cueX = cue.x,
                cueY = cue.y,
                ghostX = ghostX,
                ghostY = ghostY,
                hitBallNumber = hitBall.number,
                isLegalTarget = isBallLegalTarget(state, hitBall),
                targetLineEndX = targetEndX,
                targetLineEndY = targetEndY,
                cueDeflectEndX = deflectEndX,
                cueDeflectEndY = deflectEndY
            )
        } else {
            // Short cushion bounce preview
            val rdx = if (hitVerticalWall) -dx else dx
            val rdy = if (hitVerticalWall) dy else -dy
            val bounceLen = 0.22f
            PoolAimGuide(
                cueX = cue.x,
                cueY = cue.y,
                ghostX = ghostX,
                ghostY = ghostY,
                hitBallNumber = null,
                isLegalTarget = true,
                targetLineEndX = (ghostX + rdx * bounceLen).coerceIn(-TABLE_HALF_W, TABLE_HALF_W),
                targetLineEndY = (ghostY + rdy * bounceLen).coerceIn(-TABLE_HALF_H, TABLE_HALF_H),
                cueDeflectEndX = null,
                cueDeflectEndY = null
            )
        }
    }

    /**
     * Places the cue ball cleanly during BALL_IN_HAND (auto-resolves overlap with any object ball).
     */
    fun placeCueBall(state: BallPoolState, x: Float, y: Float): BallPoolState {
        if (state.phase != PoolPhase.BALL_IN_HAND) return state
        val (safeX, safeY) = findNearestSafeSpot(state.balls, x, y)
        val updated = state.balls.map { b ->
            if (b.isCue) b.copy(x = safeX, y = safeY, vx = 0f, vy = 0f, isPocketed = false, animScale = 1f)
            else b
        }
        return state.copy(
            balls = updated,
            phase = PoolPhase.AIMING,
            statusMessage = "Cue ball placed! Aim on table & pull Cue Power bar to strike."
        )
    }

    /**
     * Preview-moves cue ball during BALL_IN_HAND without exiting BALL_IN_HAND until confirmed.
     */
    fun previewCueBallPosition(state: BallPoolState, x: Float, y: Float): BallPoolState {
        if (state.phase != PoolPhase.BALL_IN_HAND) return state
        val (safeX, safeY) = findNearestSafeSpot(state.balls, x, y)
        val updated = state.balls.map { b ->
            if (b.isCue) b.copy(x = safeX, y = safeY, vx = 0f, vy = 0f, isPocketed = false, animScale = 1f)
            else b
        }
        return state.copy(balls = updated)
    }

    private fun findNearestSafeSpot(balls: List<PoolBall>, rawX: Float, rawY: Float): Pair<Float, Float> {
        val margin = BALL_RADIUS * 1.35f
        val cx = rawX.coerceIn(-TABLE_HALF_W + margin, TABLE_HALF_W - margin)
        val cy = rawY.coerceIn(-TABLE_HALF_H + margin, TABLE_HALF_H - margin)
        val minClear = BALL_RADIUS * 2.15f

        fun isClear(tx: Float, ty: Float): Boolean {
            val nearPocket = POCKETS.any { hypot(tx - it.x, ty - it.y) < it.radius * 1.45f }
            if (nearPocket) return false
            return balls.none { !it.isCue && !it.isPocketed && hypot(it.x - tx, it.y - ty) < minClear }
        }

        if (isClear(cx, cy)) return cx to cy

        // Spiral search outward for nearest non-overlapping point
        for (ring in 1..12) {
            val r = ring * BALL_RADIUS * 0.75f
            for (step in 0 until 16) {
                val a = (2.0 * PI * step / 16.0).toFloat()
                val tx = (cx + cos(a) * r).coerceIn(-TABLE_HALF_W + margin, TABLE_HALF_W - margin)
                val ty = (cy + sin(a) * r).coerceIn(-TABLE_HALF_H + margin, TABLE_HALF_H - margin)
                if (isClear(tx, ty)) return tx to ty
            }
        }
        return 0f to 0.85f
    }

    /**
     * Strikes the cue ball using angle (radians) and normalized power fraction (0.08..1.0).
     */
    fun shootByAngleAndPower(state: BallPoolState, aimAngleRad: Float, powerFraction: Float): BallPoolState {
        val p = powerFraction.coerceIn(0.08f, 1.0f)
        val speed = MIN_SHOT_POWER + (MAX_SHOT_POWER - MIN_SHOT_POWER) * p
        return shootCueBall(state, cos(aimAngleRad) * speed, sin(aimAngleRad) * speed)
    }

    /**
     * Strikes the cue ball with raw velocity vector (clamped to [MAX_SHOT_POWER]).
     */
    fun shootCueBall(state: BallPoolState, impulseX: Float, impulseY: Float): BallPoolState {
        if (state.phase != PoolPhase.AIMING) return state
        val mag = hypot(impulseX, impulseY)
        if (mag < 0.004f) return state
        val clampedMag = mag.coerceIn(MIN_SHOT_POWER, MAX_SHOT_POWER)
        val vx = (impulseX / mag) * clampedMag
        val vy = (impulseY / mag) * clampedMag

        val updated = state.balls.map { b ->
            if (b.isCue && !b.isPocketed) b.copy(vx = vx, vy = vy) else b
        }
        return state.copy(
            balls = updated,
            phase = PoolPhase.MOVING,
            pocketedThisShot = emptyList(),
            lastShotWasFoul = false,
            shotNumber = state.shotNumber + 1
        )
    }

    /**
     * Advances 2D billiard physics by [dt] seconds with adaptive sub-stepping (zero tunneling).
     */
    fun updatePhysics(state: BallPoolState, dt: Float = 0.016f): BallPoolState {
        if (state.phase != PoolPhase.MOVING) return state

        val clampedDt = dt.coerceIn(0.004f, 0.032f)
        val frameUnits = clampedDt * 60f
        val list = state.balls.toMutableList()
        val newlyPocketed = state.pocketedThisShot.toMutableList()

        val maxSpeed = list.filter { !it.isPocketed }.maxOfOrNull { hypot(it.vx, it.vy) } ?: 0f
        val subSteps = ceil((maxSpeed * frameUnits) / (BALL_RADIUS * 0.35f)).toInt().coerceIn(8, 20)
        val subScale = frameUnits / subSteps

        repeat(subSteps) {
            // 1. Integrate positions, check pockets & cushions
            for (i in list.indices) {
                val b = list[i]
                if (b.isPocketed) continue

                var nx = b.x + b.vx * subScale
                var ny = b.y + b.vy * subScale
                var nvx = b.vx
                var nvy = b.vy

                // Pocket capture check FIRST
                val capturedPocket = POCKETS.firstOrNull { p ->
                    hypot(nx - p.x, ny - p.y) < p.radius * POCKET_CAPTURE_MULT
                }
                if (capturedPocket != null) {
                    list[i] = b.copy(
                        x = capturedPocket.x,
                        y = capturedPocket.y,
                        vx = 0f,
                        vy = 0f,
                        isPocketed = true,
                        animScale = 0f
                    )
                    if (b.number !in newlyPocketed) newlyPocketed.add(b.number)
                    continue
                }

                // Tighter pro pocket jaw funnel (off-center shots rattle out cleanly)
                val nearJawPocket = POCKETS.firstOrNull { p ->
                    hypot(nx - p.x, ny - p.y) < p.radius * 1.18f
                }

                val limitX = TABLE_HALF_W - b.radius
                val limitY = TABLE_HALF_H - b.radius

                if (nearJawPocket != null) {
                    val pdx = nearJawPocket.x - nx
                    val pdy = nearJawPocket.y - ny
                    val pDist = hypot(pdx, pdy).coerceAtLeast(0.001f)
                    val movingToward = (nvx * pdx + nvy * pdy) > 0f
                    if (movingToward && (abs(nx) > limitX || abs(ny) > limitY)) {
                        nvx += (pdx / pDist) * 0.0018f
                        nvy += (pdy / pDist) * 0.0018f
                    }
                    // Hard safety capture if ball goes past table boundary in pocket mouth
                    if (abs(nx) > TABLE_HALF_W + 0.01f || abs(ny) > TABLE_HALF_H + 0.01f) {
                        list[i] = b.copy(
                            x = nearJawPocket.x,
                            y = nearJawPocket.y,
                            vx = 0f,
                            vy = 0f,
                            isPocketed = true,
                            animScale = 0f
                        )
                        if (b.number !in newlyPocketed) newlyPocketed.add(b.number)
                        continue
                    }
                } else {
                    // Crisp cushion reflection (never allows escaping rails!)
                    if (nx < -limitX) {
                        nx = -limitX
                        nvx = abs(nvx) * WALL_RESTITUTION
                    } else if (nx > limitX) {
                        nx = limitX
                        nvx = -abs(nvx) * WALL_RESTITUTION
                    }
                    if (ny < -limitY) {
                        ny = -limitY
                        nvy = abs(nvy) * WALL_RESTITUTION
                    } else if (ny > limitY) {
                        ny = limitY
                        nvy = -abs(nvy) * WALL_RESTITUTION
                    }
                }

                list[i] = b.copy(x = nx, y = ny, vx = nvx, vy = nvy)
            }

            // 2. Pairwise elastic ball-ball collisions
            for (i in 0 until list.size) {
                val b1 = list[i]
                if (b1.isPocketed) continue
                for (j in i + 1 until list.size) {
                    val b2 = list[j]
                    if (b2.isPocketed) continue

                    val dx = b2.x - b1.x
                    val dy = b2.y - b1.y
                    val distSq = dx * dx + dy * dy
                    val minDist = b1.radius + b2.radius
                    if (distSq < minDist * minDist) {
                        val dist = if (distSq > 1e-8f) sqrt(distSq) else 0.001f
                        val nx = if (distSq > 1e-8f) dx / dist else 1f
                        val ny = if (distSq > 1e-8f) dy / dist else 0f

                        // Positional correction so balls never stay overlapped
                        val overlap = (minDist - dist) * 0.505f
                        var b1x = (b1.x - nx * overlap).coerceIn(-TABLE_HALF_W + b1.radius * 0.5f, TABLE_HALF_W - b1.radius * 0.5f)
                        var b1y = (b1.y - ny * overlap).coerceIn(-TABLE_HALF_H + b1.radius * 0.5f, TABLE_HALF_H - b1.radius * 0.5f)
                        var b2x = (b2.x + nx * overlap).coerceIn(-TABLE_HALF_W + b2.radius * 0.5f, TABLE_HALF_W - b2.radius * 0.5f)
                        var b2y = (b2.y + ny * overlap).coerceIn(-TABLE_HALF_H + b2.radius * 0.5f, TABLE_HALF_H - b2.radius * 0.5f)

                        val rvx = b2.vx - b1.vx
                        val rvy = b2.vy - b1.vy
                        val velAlongNormal = rvx * nx + rvy * ny

                        var b1vx = b1.vx
                        var b1vy = b1.vy
                        var b2vx = b2.vx
                        var b2vy = b2.vy

                        if (velAlongNormal < 0f) {
                            val jImpulse = -(1f + RESTITUTION) * velAlongNormal * 0.5f
                            val ix = jImpulse * nx
                            val iy = jImpulse * ny
                            b1vx -= ix
                            b1vy -= iy
                            b2vx += ix
                            b2vy += iy
                        }

                        list[i] = b1.copy(x = b1x, y = b1y, vx = b1vx, vy = b1vy)
                        list[j] = b2.copy(x = b2x, y = b2y, vx = b2vx, vy = b2vy)
                    }
                }
            }
        }

        // 3. Apply frame-rate-independent cloth rolling friction
        val frictionFactor = FRICTION.toDouble().pow(frameUnits.toDouble()).toFloat()
        var anyMoving = false
        for (i in list.indices) {
            val b = list[i]
            if (b.isPocketed) continue
            var nvx = b.vx * frictionFactor
            var nvy = b.vy * frictionFactor
            val spd = hypot(nvx, nvy)
            if (spd < STOP_THRESHOLD) {
                nvx = 0f
                nvy = 0f
            } else {
                anyMoving = true
            }
            list[i] = b.copy(vx = nvx, vy = nvy)
        }

        val intermediate = state.copy(balls = list, pocketedThisShot = newlyPocketed)
        return if (!anyMoving) {
            evaluateShotResult(intermediate)
        } else {
            intermediate
        }
    }

    private fun evaluateShotResult(state: BallPoolState): BallPoolState {
        val pocketed = state.pocketedThisShot
        val cueScratched = 0 in pocketed
        val eightPocketed = 8 in pocketed
        val solidsPocketed = pocketed.filter { it in 1..7 }
        val stripesPocketed = pocketed.filter { it in 9..15 }

        var p1Group = state.player1Group
        var p2Group = state.player2Group
        val activeTurn = state.turn
        val opponent = if (activeTurn == PoolTurn.PLAYER_1) PoolTurn.PLAYER_2 else PoolTurn.PLAYER_1

        // 1. Check 8-Ball Win / Early-8 Loss
        if (eightPocketed) {
            val activeGroup = if (activeTurn == PoolTurn.PLAYER_1) p1Group else p2Group
            val activeCleared = when (activeGroup) {
                PoolBallGroup.SOLIDS -> state.balls.none { it.isSolid && !it.isPocketed }
                PoolBallGroup.STRIPES -> state.balls.none { it.isStripe && !it.isPocketed }
                PoolBallGroup.OPEN -> false
            }
            val matchWinner = if (activeCleared && !cueScratched) activeTurn else opponent
            val msg = when {
                activeCleared && !cueScratched ->
                    if (activeTurn == PoolTurn.PLAYER_1) "🏆 Clean 8-Ball sink! You Win!" else "🏆 Opponent sank the 8-Ball!"
                cueScratched -> "Foul! Scratched on the 8-Ball — ${if (matchWinner == PoolTurn.PLAYER_1) "You Win!" else "Opponent Wins!"}"
                else -> "Early 8-Ball Foul! ${if (matchWinner == PoolTurn.PLAYER_1) "You Win!" else "Opponent Wins!"}"
            }
            return finalizeCounts(
                state.copy(
                    phase = PoolPhase.GAME_OVER,
                    winner = matchWinner,
                    pocketedThisShot = emptyList(),
                    isBreakShot = false,
                    statusMessage = msg
                ),
                p1Group,
                p2Group
            )
        }

        // 2. Claim Solids vs Stripes when table is Open (after non-scratch legal pocket)
        var groupJustClaimed = false
        if (p1Group == PoolBallGroup.OPEN && !cueScratched && !state.isBreakShot) {
            if (solidsPocketed.isNotEmpty() && stripesPocketed.isEmpty()) {
                if (activeTurn == PoolTurn.PLAYER_1) {
                    p1Group = PoolBallGroup.SOLIDS; p2Group = PoolBallGroup.STRIPES
                } else {
                    p2Group = PoolBallGroup.SOLIDS; p1Group = PoolBallGroup.STRIPES
                }
                groupJustClaimed = true
            } else if (stripesPocketed.isNotEmpty() && solidsPocketed.isEmpty()) {
                if (activeTurn == PoolTurn.PLAYER_1) {
                    p1Group = PoolBallGroup.STRIPES; p2Group = PoolBallGroup.SOLIDS
                } else {
                    p2Group = PoolBallGroup.STRIPES; p1Group = PoolBallGroup.SOLIDS
                }
                groupJustClaimed = true
            } else if (solidsPocketed.isNotEmpty() && stripesPocketed.isNotEmpty()) {
                val firstObj = pocketed.firstOrNull { it != 0 && it != 8 } ?: 1
                val firstIsSolid = firstObj in 1..7
                if (activeTurn == PoolTurn.PLAYER_1) {
                    p1Group = if (firstIsSolid) PoolBallGroup.SOLIDS else PoolBallGroup.STRIPES
                    p2Group = if (firstIsSolid) PoolBallGroup.STRIPES else PoolBallGroup.SOLIDS
                } else {
                    p2Group = if (firstIsSolid) PoolBallGroup.SOLIDS else PoolBallGroup.STRIPES
                    p1Group = if (firstIsSolid) PoolBallGroup.STRIPES else PoolBallGroup.SOLIDS
                }
                groupJustClaimed = true
            }
        }

        // 3. Scratch Foul -> Opponent receives BALL_IN_HAND
        if (cueScratched) {
            val (safeX, safeY) = findNearestSafeSpot(state.balls, 0f, 0.85f)
            val restoredBalls = state.balls.map { b ->
                if (b.isCue) b.copy(x = safeX, y = safeY, vx = 0f, vy = 0f, isPocketed = false, animScale = 1f)
                else b
            }
            val msg = if (opponent == PoolTurn.PLAYER_1) {
                "Opponent scratched! Ball-in-Hand — drag Cue Ball to place & tap Confirm."
            } else {
                "Scratch foul! ${if (state.isVsBot) "Bot" else "Player 2"} gets Ball-in-Hand."
            }
            return finalizeCounts(
                state.copy(
                    balls = restoredBalls,
                    turn = opponent,
                    phase = PoolPhase.BALL_IN_HAND,
                    player1Group = p1Group,
                    player2Group = p2Group,
                    pocketedThisShot = emptyList(),
                    isBreakShot = false,
                    lastShotWasFoul = true,
                    statusMessage = msg
                ),
                p1Group,
                p2Group
            )
        }

        // 4. Did shooter legally pocket one of their own balls?
        val activeGroup = if (activeTurn == PoolTurn.PLAYER_1) p1Group else p2Group
        val sankOwnBall = when (activeGroup) {
            PoolBallGroup.OPEN -> solidsPocketed.isNotEmpty() || stripesPocketed.isNotEmpty()
            PoolBallGroup.SOLIDS -> solidsPocketed.isNotEmpty()
            PoolBallGroup.STRIPES -> stripesPocketed.isNotEmpty()
        }

        val nextTurn = if (sankOwnBall) activeTurn else opponent
        val msg = when {
            groupJustClaimed -> {
                val grpName = if (activeGroup == PoolBallGroup.SOLIDS) "Solids (1–7)" else "Stripes (9–15)"
                val who = if (activeTurn == PoolTurn.PLAYER_1) "You claimed" else "Opponent claimed"
                "$who $grpName! Shoot again."
            }
            sankOwnBall -> {
                if (activeTurn == PoolTurn.PLAYER_1) "Nice pot! Your turn continues."
                else "${if (state.isVsBot) "Bot" else "Player 2"} potted a ball and shoots again."
            }
            else -> {
                if (nextTurn == PoolTurn.PLAYER_1) "Your turn! Drag on table to aim & pull Cue Power bar."
                else "${if (state.isVsBot) "Bot" else "Player 2"}'s turn."
            }
        }

        return finalizeCounts(
            state.copy(
                turn = nextTurn,
                phase = PoolPhase.AIMING,
                player1Group = p1Group,
                player2Group = p2Group,
                pocketedThisShot = emptyList(),
                isBreakShot = false,
                lastShotWasFoul = false,
                statusMessage = msg
            ),
            p1Group,
            p2Group
        )
    }

    private fun finalizeCounts(
        state: BallPoolState,
        p1Group: PoolBallGroup,
        p2Group: PoolBallGroup
    ): BallPoolState {
        val solidsDown = state.balls.count { it.isSolid && it.isPocketed }
        val stripesDown = state.balls.count { it.isStripe && it.isPocketed }
        val p1Count = when (p1Group) {
            PoolBallGroup.SOLIDS -> solidsDown
            PoolBallGroup.STRIPES -> stripesDown
            PoolBallGroup.OPEN -> 0
        }
        val p2Count = when (p2Group) {
            PoolBallGroup.SOLIDS -> solidsDown
            PoolBallGroup.STRIPES -> stripesDown
            PoolBallGroup.OPEN -> 0
        }
        return state.copy(
            player1Group = p1Group,
            player2Group = p2Group,
            player1Pocketed = p1Count,
            player2Pocketed = p2Count
        )
    }
}

object BallPoolBotAi {
    data class PoolShot(val angleRad: Float, val powerFraction: Float) {
        val impulseX: Float get() = cos(angleRad) * (BallPoolEngine.MIN_SHOT_POWER + (BallPoolEngine.MAX_SHOT_POWER - BallPoolEngine.MIN_SHOT_POWER) * powerFraction)
        val impulseY: Float get() = sin(angleRad) * (BallPoolEngine.MIN_SHOT_POWER + (BallPoolEngine.MAX_SHOT_POWER - BallPoolEngine.MIN_SHOT_POWER) * powerFraction)
    }

    /**
     * Picks a clean unobstructed Ball-in-Hand spot for the Bot behind a legal target ball.
     */
    fun chooseBallInHandSpot(state: BallPoolState): Pair<Float, Float> {
        val legalTargets = state.balls.filter { BallPoolEngine.isBallLegalTarget(state, it) }
        for (target in legalTargets) {
            for (pocket in BallPoolEngine.POCKETS) {
                val dx = target.x - pocket.x
                val dy = target.y - pocket.y
                val dist = hypot(dx, dy).coerceAtLeast(0.01f)
                val idealX = (target.x + (dx / dist) * 0.42f).coerceIn(-BallPoolEngine.TABLE_HALF_W + 0.14f, BallPoolEngine.TABLE_HALF_W - 0.14f)
                val idealY = (target.y + (dy / dist) * 0.42f).coerceIn(-BallPoolEngine.TABLE_HALF_H + 0.14f, BallPoolEngine.TABLE_HALF_H - 0.14f)
                val clear = state.balls.none { !it.isCue && !it.isPocketed && hypot(it.x - idealX, it.y - idealY) < BallPoolEngine.BALL_RADIUS * 2.4f }
                if (clear) return idealX to idealY
            }
        }
        return 0f to 0.72f
    }

    fun computeBotShot(state: BallPoolState, accuracyPercent: Int): PoolShot {
        val cue = state.balls.firstOrNull { it.isCue && !it.isPocketed }
            ?: return PoolShot(-PI.toFloat() / 2f, 0.7f)

        val candidates = state.balls.filter { BallPoolEngine.isBallLegalTarget(state, it) }
        if (candidates.isEmpty()) {
            return PoolShot(-PI.toFloat() / 2f, 0.75f)
        }

        var bestAngle = atan2(candidates.first().y - cue.y, candidates.first().x - cue.x)
        var bestScore = -1e9f
        var bestPower = 0.65f

        for (target in candidates) {
            for (pocket in BallPoolEngine.POCKETS) {
                val pDx = target.x - pocket.x
                val pDy = target.y - pocket.y
                val pDist = hypot(pDx, pDy).coerceAtLeast(0.01f)

                val ghostX = target.x + (pDx / pDist) * (BallPoolEngine.BALL_RADIUS * 2.0f)
                val ghostY = target.y + (pDy / pDist) * (BallPoolEngine.BALL_RADIUS * 2.0f)

                val cDx = ghostX - cue.x
                val cDy = ghostY - cue.y
                val cDist = hypot(cDx, cDy).coerceAtLeast(0.01f)

                // Alignment between cue->ghost and target->pocket (1.0 = dead straight)
                val dot = ((cDx / cDist) * (-pDx / pDist)) + ((cDy / cDist) * (-pDy / pDist))
                if (dot < 0.22f) continue

                // Penalize obstructed paths
                val blocked = state.balls.any { other ->
                    if (other.isPocketed || other.isCue || other.number == target.number) false
                    else isPointNearSegment(other.x, other.y, cue.x, cue.y, ghostX, ghostY, BallPoolEngine.BALL_RADIUS * 2.05f) ||
                        isPointNearSegment(other.x, other.y, target.x, target.y, pocket.x, pocket.y, BallPoolEngine.BALL_RADIUS * 1.95f)
                }

                val score = dot * 4.8f - (pDist + cDist) * 0.90f - (if (blocked) 4.4f else 0f)
                if (score > bestScore) {
                    bestScore = score
                    bestAngle = atan2(cDy, cDx)
                    val cutPower = (0.36f + (pDist + cDist) * 0.21f) / dot.coerceAtLeast(0.55f)
                    bestPower = cutPower.coerceIn(0.38f, 0.94f)
                }
            }
        }

        // Sharper Pro Bot angular precision scaled by botAccuracy
        val acc = accuracyPercent.coerceIn(10, 100)
        val maxErrRad = ((100 - acc) / 100f) * 0.075f
        val err = (Random.nextFloat() * 2f - 1f) * maxErrRad
        return PoolShot(angleRad = bestAngle + err, powerFraction = bestPower)
    }

    private fun isPointNearSegment(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
        threshold: Float
    ): Boolean {
        val abx = bx - ax
        val aby = by - ay
        val lenSq = abx * abx + aby * aby
        if (lenSq < 1e-6f) return false
        val t = (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
        val projX = ax + t * abx
        val projY = ay + t * aby
        return hypot(px - projX, py - projY) < threshold
    }
}
