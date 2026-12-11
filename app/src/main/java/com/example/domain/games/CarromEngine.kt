package com.example.domain.games

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class CarromPieceType {
    WHITE,
    BLACK,
    QUEEN,
    STRIKER
}

enum class CarromTurn {
    PLAYER_1, // Bottom player (White)
    PLAYER_2  // Top player / Bot (Black)
}

enum class CarromPhase {
    AIMING,
    MOVING,
    ROUND_OVER
}

enum class CarromMode(val title: String) {
    FREESTYLE("Freestyle"),
    CLASSIC("Classic"),
    DISC_POOL("Disc Pool")
}

enum class QueenStatus {
    ON_BOARD,
    POCKETED_PENDING_COVER,
    COVERED_BY_P1,
    COVERED_BY_P2
}

data class CarromPiece(
    val id: Int,
    val type: CarromPieceType,
    val x: Float,
    val y: Float,
    val vx: Float = 0f,
    val vy: Float = 0f,
    val radius: Float = if (type == CarromPieceType.STRIKER) 0.082f else 0.055f,
    val isPocketed: Boolean = false,
    val animScale: Float = 1.0f,
    val pocketId: Int = -1
)

data class CarromPocket(
    val id: Int,
    val x: Float,
    val y: Float,
    val radius: Float = 0.095f
)

data class CarromGameState(
    val pieces: List<CarromPiece>,
    val turn: CarromTurn = CarromTurn.PLAYER_1,
    val phase: CarromPhase = CarromPhase.AIMING,
    val mode: CarromMode = CarromMode.CLASSIC,
    val strikerBaselineX: Float = 0.0f,
    val strikerBaselineY: Float = 0.65f,
    val queenStatus: QueenStatus = QueenStatus.ON_BOARD,
    val queenPendingCoverBy: CarromTurn? = null,
    val queenPocketedThisTurn: Boolean = false,
    val coinPocketedThisTurn: Boolean = false,
    val foulOccurredThisTurn: Boolean = false,
    val player1Score: Int = 0,
    val player2Score: Int = 0,
    val player1PocketedCount: Int = 0,
    val player2PocketedCount: Int = 0,
    val isVsBot: Boolean = true,
    val botAccuracy: Int = 95,
    val winner: CarromTurn? = null,
    val statusMessage: String = "",
    val recentScoreToast: String? = null,
    val shotNumber: Int = 0,
    val lastPocketedPieceType: CarromPieceType? = null
)

object CarromEngine {
    const val BOARD_BOUND = 0.88f
    const val BASELINE_MAX_X = 0.60f
    const val FRICTION = 0.974f
    const val RESTITUTION = 0.80f
    const val MIN_VELOCITY = 0.0045f
    // Tuned lower max striker power so shots feel crisp, realistic, and controllable
    const val MAX_IMPULSE = 0.56f
    // Standard freestyle target (9 white x20 + 9 black x10 + queen 50 = 320 total) — first to 160 wins.
    const val FREESTYLE_WIN_SCORE = 160
    /** A piece only drops once its centre is this deep inside the pocket mouth (no more 'magnet' pockets). */
    const val POCKET_CAPTURE_FACTOR = 0.62f
    /** Coins arriving faster than this rattle out of the jaws instead of dropping (unless dead-centre). */
    const val POCKET_RATTLE_SPEED = 0.115f

    val POCKETS = listOf(
        CarromPocket(1, -0.83f, -0.83f), // Top-Left
        CarromPocket(2, 0.83f, -0.83f),  // Top-Right
        CarromPocket(3, -0.83f, 0.83f),  // Bottom-Left
        CarromPocket(4, 0.83f, 0.83f)   // Bottom-Right
    )

    fun newGame(
        isVsBot: Boolean = true,
        botAccuracy: Int = 95,
        mode: CarromMode = CarromMode.CLASSIC
    ): CarromGameState {
        val includeQueen = mode != CarromMode.DISC_POOL
        val pieces = setupInitialPieces(includeQueen = includeQueen)
        val initialStatus = when (mode) {
            CarromMode.FREESTYLE -> "Freestyle • Any coin scores (160 pts wins)"
            CarromMode.DISC_POOL -> "Disc Pool • Pocket all 9 of your color!"
            CarromMode.CLASSIC -> "Classic • P1 White vs P2 Black + Queen"
        }
        return CarromGameState(
            pieces = pieces,
            turn = CarromTurn.PLAYER_1,
            phase = CarromPhase.AIMING,
            mode = mode,
            strikerBaselineX = 0f,
            strikerBaselineY = 0.65f,
            queenStatus = QueenStatus.ON_BOARD,
            isVsBot = isVsBot,
            botAccuracy = botAccuracy,
            statusMessage = initialStatus
        )
    }

    private fun setupInitialPieces(includeQueen: Boolean = true): List<CarromPiece> {
        val list = mutableListOf<CarromPiece>()
        var nextId = 0

        // 1. Red Queen at exact center (0, 0) for Classic & Freestyle modes
        if (includeQueen) {
            list.add(
                CarromPiece(
                    id = nextId++,
                    type = CarromPieceType.QUEEN,
                    x = 0f,
                    y = 0f
                )
            )
        }

        // 2. Ring 1: 6 pieces (alternating White, Black, White, Black, White, Black)
        val r1 = 0.114f
        for (i in 0 until 6) {
            val angle = i * (PI.toFloat() / 3f)
            val type = if (i % 2 == 0) CarromPieceType.WHITE else CarromPieceType.BLACK
            list.add(
                CarromPiece(
                    id = nextId++,
                    type = type,
                    x = r1 * cos(angle),
                    y = r1 * sin(angle)
                )
            )
        }

        // 3. Ring 2: 12 pieces (6 White, 6 Black alternating)
        val r2 = 0.228f
        for (i in 0 until 12) {
            val angle = (i * (PI.toFloat() / 6f)) + (PI.toFloat() / 12f)
            val type = if (i % 2 == 0) CarromPieceType.WHITE else CarromPieceType.BLACK
            list.add(
                CarromPiece(
                    id = nextId++,
                    type = type,
                    x = r2 * cos(angle),
                    y = r2 * sin(angle)
                )
            )
        }

        // 4. Striker placed on Player 1 baseline
        list.add(
            CarromPiece(
                id = nextId,
                type = CarromPieceType.STRIKER,
                x = 0f,
                y = 0.65f
            )
        )

        return list
    }

    fun setStrikerBaselineX(state: CarromGameState, x: Float): CarromGameState {
        if (state.phase != CarromPhase.AIMING) return state
        val desiredX = x.coerceIn(-BASELINE_MAX_X, BASELINE_MAX_X)
        val safeX = findNonOverlappingBaselineX(
            pieces = state.pieces,
            desiredX = desiredX,
            baselineY = state.strikerBaselineY,
            preferRight = desiredX >= state.strikerBaselineX
        )
        val updatedPieces = state.pieces.map { piece ->
            if (piece.type == CarromPieceType.STRIKER) {
                piece.copy(x = safeX, y = state.strikerBaselineY, vx = 0f, vy = 0f)
            } else piece
        }
        return state.copy(strikerBaselineX = safeX, pieces = updatedPieces)
    }

    private fun findNonOverlappingBaselineX(
        pieces: List<CarromPiece>,
        desiredX: Float,
        baselineY: Float,
        preferRight: Boolean = true
    ): Float {
        val strikerRadius = 0.082f
        fun overlaps(testX: Float): Boolean = pieces.any { p ->
            p.type != CarromPieceType.STRIKER && !p.isPocketed && p.pocketId == -1 && run {
                val dx = p.x - testX
                val dy = p.y - baselineY
                val minDist = p.radius + strikerRadius + 0.004f
                (dx * dx + dy * dy) < (minDist * minDist)
            }
        }
        if (!overlaps(desiredX)) return desiredX
        // First scan full remaining baseline in the player's drag direction so striker glides past blocking coins
        for (step in 1..65) {
            val delta = step * 0.02f
            val cand = if (preferRight) desiredX + delta else desiredX - delta
            if (cand in -BASELINE_MAX_X..BASELINE_MAX_X && !overlaps(cand)) return cand
        }
        // Only search the opposite direction if no slot exists ahead
        for (step in 1..65) {
            val delta = step * 0.02f
            val fallback = if (preferRight) desiredX - delta else desiredX + delta
            if (fallback in -BASELINE_MAX_X..BASELINE_MAX_X && !overlaps(fallback)) return fallback
        }
        return desiredX
    }

    fun shootStriker(state: CarromGameState, impulseX: Float, impulseY: Float): CarromGameState {
        if (state.phase != CarromPhase.AIMING) return state

        val magnitude = sqrt(impulseX * impulseX + impulseY * impulseY)
        val scale = if (magnitude > MAX_IMPULSE) MAX_IMPULSE / magnitude else 1.0f
        val finalVx = impulseX * scale
        val finalVy = impulseY * scale

        val updatedPieces = state.pieces.map { piece ->
            if (piece.type == CarromPieceType.STRIKER) {
                piece.copy(
                    vx = finalVx,
                    vy = finalVy,
                    isPocketed = false,
                    animScale = 1.0f
                )
            } else piece
        }

        return state.copy(
            pieces = updatedPieces,
            phase = CarromPhase.MOVING,
            coinPocketedThisTurn = false,
            queenPocketedThisTurn = false,
            foulOccurredThisTurn = false,
            recentScoreToast = null,
            lastPocketedPieceType = null,
            shotNumber = state.shotNumber + 1
        )
    }

    fun updatePhysics(state: CarromGameState, dt: Float = 0.016f): CarromGameState {
        if (state.phase != CarromPhase.MOVING) return state

        val pieces = state.pieces.map { it.copy() }.toMutableList()
        var coinPocketed = state.coinPocketedThisTurn
        var queenPocketed = state.queenPocketedThisTurn
        var foulOccurred = state.foulOccurredThisTurn
        var p1ScoreDelta = 0
        var p2ScoreDelta = 0
        var p1CountDelta = 0
        var p2CountDelta = 0
        var scoreToast: String? = state.recentScoreToast
        var lastType: CarromPieceType? = state.lastPocketedPieceType
        var newQueenStatus = state.queenStatus

        val subSteps = 2
        val subDt = dt / subSteps
        val subStep = ((subDt) * 60f).coerceIn(0.2f, 1.0f)
        val frictionFactor = FRICTION.toDouble().pow(subStep.toDouble()).toFloat()
        var newQueenPendingBy = state.queenPendingCoverBy

        repeat(subSteps) {
            // 1. Move & apply frame-rate normalized friction
            for (i in pieces.indices) {
                val p = pieces[i]
                if (p.isPocketed) continue

                // Pocket sink animation progress
                if (p.pocketId != -1) {
                    val targetPocket = POCKETS.first { it.id == p.pocketId }
                    val newScale = (p.animScale - 3.5f * subDt).coerceAtLeast(0f)
                    val lerp = (0.25f * subStep).coerceAtMost(0.6f)
                    val newX = p.x + (targetPocket.x - p.x) * lerp
                    val newY = p.y + (targetPocket.y - p.y) * lerp
                    if (newScale <= 0.05f) {
                        pieces[i] = p.copy(
                            isPocketed = true,
                            animScale = 0f,
                            x = targetPocket.x,
                            y = targetPocket.y,
                            vx = 0f,
                            vy = 0f
                        )
                    } else {
                        pieces[i] = p.copy(animScale = newScale, x = newX, y = newY, vx = 0f, vy = 0f)
                    }
                    continue
                }

                var vx = p.vx * frictionFactor
                var vy = p.vy * frictionFactor
                if (abs(vx) < MIN_VELOCITY) vx = 0f
                if (abs(vy) < MIN_VELOCITY) vy = 0f

                var x = p.x + vx * subStep
                var y = p.y + vy * subStep

                // Cushion wall bounce with controlled restitution
                val bound = BOARD_BOUND - p.radius
                if (x < -bound) {
                    x = -bound
                    vx = -vx * RESTITUTION
                } else if (x > bound) {
                    x = bound
                    vx = -vx * RESTITUTION
                }
                if (y < -bound) {
                    y = -bound
                    vy = -vy * RESTITUTION
                } else if (y > bound) {
                    y = bound
                    vy = -vy * RESTITUTION
                }

                pieces[i] = p.copy(x = x, y = y, vx = vx, vy = vy)
            }

            // 2. Elastic Piece-on-Piece collisions (smooth damped transfer for realistic feel)
            val pieceCount = pieces.size
            for (i in 0 until pieceCount) {
                val p1 = pieces[i]
                if (p1.isPocketed || p1.pocketId != -1) continue

                for (j in (i + 1) until pieceCount) {
                    val p2 = pieces[j]
                    if (p2.isPocketed || p2.pocketId != -1) continue

                    val dx = p2.x - p1.x
                    val dy = p2.y - p1.y
                    val dist = sqrt(dx * dx + dy * dy)
                    val minDist = p1.radius + p2.radius

                    if (dist < minDist && dist > 0.0001f) {
                        val nx = dx / dist
                        val ny = dy / dist

                        // Positional overlap resolution
                        val overlap = 0.5f * (minDist - dist)
                        val p1NewX = p1.x - nx * overlap
                        val p1NewY = p1.y - ny * overlap
                        val p2NewX = p2.x + nx * overlap
                        val p2NewY = p2.y + ny * overlap

                        // Elastic momentum transfer (balanced 2.1x striker mass & 0.86 elasticity)
                        val dvx = p2.vx - p1.vx
                        val dvy = p2.vy - p1.vy
                        val velAlongNormal = dvx * nx + dvy * ny

                        if (velAlongNormal < 0f) {
                            val m1 = if (p1.type == CarromPieceType.STRIKER) 2.1f else 1.0f
                            val m2 = if (p2.type == CarromPieceType.STRIKER) 2.1f else 1.0f
                            val impulse = -(1f + 0.86f) * velAlongNormal / (1f / m1 + 1f / m2)

                            val p1NewVx = p1.vx - (impulse / m1) * nx
                            val p1NewVy = p1.vy - (impulse / m1) * ny
                            val p2NewVx = p2.vx + (impulse / m2) * nx
                            val p2NewVy = p2.vy + (impulse / m2) * ny

                            pieces[i] = pieces[i].copy(x = p1NewX, y = p1NewY, vx = p1NewVx, vy = p1NewVy)
                            pieces[j] = pieces[j].copy(x = p2NewX, y = p2NewY, vx = p2NewVx, vy = p2NewVy)
                        } else {
                            pieces[i] = pieces[i].copy(x = p1NewX, y = p1NewY)
                            pieces[j] = pieces[j].copy(x = p2NewX, y = p2NewY)
                        }
                    }
                }
            }

            // 3. Pocket capture check (mode-aware scoring: FREESTYLE vs CLASSIC vs DISC_POOL)
            for (i in pieces.indices) {
                val p = pieces[i]
                if (p.isPocketed || p.pocketId != -1) continue

                for (pocket in POCKETS) {
                    val dx = p.x - pocket.x
                    val dy = p.y - pocket.y
                    val dist = sqrt(dx * dx + dy * dy)
                    val captureRadius = pocket.radius - p.radius * (1f - POCKET_CAPTURE_FACTOR)
                    if (dist < captureRadius) {
                        val speed = sqrt(p.vx * p.vx + p.vy * p.vy)
                        val deadCentre = dist < captureRadius * 0.45f
                        if (speed > POCKET_RATTLE_SPEED && !deadCentre) {
                            // Jaw rattle: too fast & off-centre -> kicks back out along the pocket normal
                            val nx = if (dist > 0.0001f) dx / dist else 0f
                            val ny = if (dist > 0.0001f) dy / dist else 0f
                            val vn = p.vx * nx + p.vy * ny
                            val rvx = (p.vx - 2f * vn * nx) * 0.55f
                            val rvy = (p.vy - 2f * vn * ny) * 0.55f
                            pieces[i] = p.copy(
                                x = pocket.x + nx * captureRadius * 1.02f,
                                y = pocket.y + ny * captureRadius * 1.02f,
                                vx = rvx,
                                vy = rvy
                            )
                            break
                        }
                        pieces[i] = p.copy(pocketId = pocket.id, vx = 0f, vy = 0f)

                        if (state.mode == CarromMode.FREESTYLE) {
                            when (p.type) {
                                CarromPieceType.STRIKER -> {
                                    foulOccurred = true
                                    scoreToast = "Foul! Striker Pocketed (-10)"
                                    lastType = CarromPieceType.STRIKER
                                }
                                CarromPieceType.WHITE, CarromPieceType.BLACK -> {
                                    lastType = p.type
                                    val pts = if (p.type == CarromPieceType.WHITE) 20 else 10
                                    coinPocketed = true
                                    if (state.turn == CarromTurn.PLAYER_1) {
                                        p1ScoreDelta += pts
                                        p1CountDelta += 1
                                    } else {
                                        p2ScoreDelta += pts
                                        p2CountDelta += 1
                                    }
                                    scoreToast = if (p.type == CarromPieceType.WHITE) "+20 White Coin!" else "+10 Black Coin!"
                                    if (newQueenStatus == QueenStatus.POCKETED_PENDING_COVER && newQueenPendingBy == state.turn) {
                                        newQueenStatus = if (state.turn == CarromTurn.PLAYER_1) QueenStatus.COVERED_BY_P1 else QueenStatus.COVERED_BY_P2
                                        newQueenPendingBy = null
                                        if (state.turn == CarromTurn.PLAYER_1) p1ScoreDelta += 50 else p2ScoreDelta += 50
                                        scoreToast = "Queen Covered! +50"
                                    }
                                }
                                CarromPieceType.QUEEN -> {
                                    queenPocketed = true
                                    lastType = CarromPieceType.QUEEN
                                    if (coinPocketed) {
                                        if (state.turn == CarromTurn.PLAYER_1) {
                                            newQueenStatus = QueenStatus.COVERED_BY_P1
                                            p1ScoreDelta += 50
                                        } else {
                                            newQueenStatus = QueenStatus.COVERED_BY_P2
                                            p2ScoreDelta += 50
                                        }
                                        newQueenPendingBy = null
                                        scoreToast = "Queen Covered! +50"
                                    } else {
                                        newQueenStatus = QueenStatus.POCKETED_PENDING_COVER
                                        newQueenPendingBy = state.turn
                                        scoreToast = "Queen Pocketed! Cover for +50!"
                                    }
                                }
                            }
                        } else {
                            // CLASSIC & DISC_POOL rules (P1 = White, P2 = Black)
                            when (p.type) {
                                CarromPieceType.STRIKER -> {
                                    foulOccurred = true
                                    scoreToast = "Foul! Striker Pocketed"
                                    lastType = CarromPieceType.STRIKER
                                }
                                CarromPieceType.WHITE -> {
                                    lastType = CarromPieceType.WHITE
                                    p1ScoreDelta += 10
                                    p1CountDelta += 1
                                    if (state.turn == CarromTurn.PLAYER_1) {
                                        coinPocketed = true
                                        scoreToast = "+10 White Coin!"
                                        if (newQueenStatus == QueenStatus.POCKETED_PENDING_COVER && newQueenPendingBy == CarromTurn.PLAYER_1) {
                                            newQueenStatus = QueenStatus.COVERED_BY_P1
                                            newQueenPendingBy = null
                                            p1ScoreDelta += 25
                                            scoreToast = "Queen Covered! +25"
                                        }
                                    } else {
                                        scoreToast = "White Coin Pocketed (+10 P1)"
                                    }
                                }
                                CarromPieceType.BLACK -> {
                                    lastType = CarromPieceType.BLACK
                                    p2ScoreDelta += 10
                                    p2CountDelta += 1
                                    if (state.turn == CarromTurn.PLAYER_2) {
                                        coinPocketed = true
                                        scoreToast = "+10 Black Coin!"
                                        if (newQueenStatus == QueenStatus.POCKETED_PENDING_COVER && newQueenPendingBy == CarromTurn.PLAYER_2) {
                                            newQueenStatus = QueenStatus.COVERED_BY_P2
                                            newQueenPendingBy = null
                                            p2ScoreDelta += 25
                                            scoreToast = "Queen Covered! +25"
                                        }
                                    } else {
                                        scoreToast = "Black Coin Pocketed (+10 P2)"
                                    }
                                }
                                CarromPieceType.QUEEN -> {
                                    queenPocketed = true
                                    lastType = CarromPieceType.QUEEN
                                    if (coinPocketed) {
                                        if (state.turn == CarromTurn.PLAYER_1) {
                                            newQueenStatus = QueenStatus.COVERED_BY_P1
                                            p1ScoreDelta += 25
                                        } else {
                                            newQueenStatus = QueenStatus.COVERED_BY_P2
                                            p2ScoreDelta += 25
                                        }
                                        newQueenPendingBy = null
                                        scoreToast = "Queen Covered! +25"
                                    } else {
                                        newQueenStatus = QueenStatus.POCKETED_PENDING_COVER
                                        newQueenPendingBy = state.turn
                                        scoreToast = "Queen Pocketed! Cover Next Shot!"
                                    }
                                }
                            }
                        }
                        break
                    }
                }
            }
        }

        // 4. Check if all motion has stopped
        val isStillMoving = pieces.any {
            (!it.isPocketed && (it.vx != 0f || it.vy != 0f)) || (it.pocketId != -1 && !it.isPocketed)
        }

        if (isStillMoving) {
            return state.copy(
                pieces = pieces,
                coinPocketedThisTurn = coinPocketed,
                queenPocketedThisTurn = queenPocketed,
                foulOccurredThisTurn = foulOccurred,
                player1Score = state.player1Score + p1ScoreDelta,
                player2Score = state.player2Score + p2ScoreDelta,
                player1PocketedCount = state.player1PocketedCount + p1CountDelta,
                player2PocketedCount = state.player2PocketedCount + p2CountDelta,
                queenStatus = newQueenStatus,
                queenPendingCoverBy = newQueenPendingBy,
                recentScoreToast = scoreToast,
                lastPocketedPieceType = lastType
            )
        }

        // --- Motion has stopped: Settle Turn & Check Game Over ---
        var finalPieces = pieces.map { it.copy() }.toMutableList()

        // Settle Queen Cover rule:
        // - If Queen was pocketed THIS shot without a foul, player gets the immediate next shot to cover it.
        // - If Queen was ALREADY pending cover from the previous shot (or a foul occurred) and wasn't covered, return Queen to center!
        val queenFailedCover = newQueenStatus == QueenStatus.POCKETED_PENDING_COVER &&
            (foulOccurred || (!queenPocketed && !coinPocketed))
        if (queenFailedCover) {
            newQueenStatus = QueenStatus.ON_BOARD
            newQueenPendingBy = null
            finalPieces = finalPieces.map { p ->
                if (p.type == CarromPieceType.QUEEN) {
                    p.copy(x = 0f, y = 0f, vx = 0f, vy = 0f, isPocketed = false, animScale = 1.0f, pocketId = -1)
                } else p
            }.toMutableList()
            scoreToast = "Queen Uncovered • Returned to Center"
        }

        // Settle Striker Foul penalty: return one previously pocketed piece to center
        if (foulOccurred) {
            val pocketedIndex = if (state.mode == CarromMode.FREESTYLE) {
                finalPieces.indexOfFirst { (it.type == CarromPieceType.BLACK || it.type == CarromPieceType.WHITE) && it.isPocketed }
            } else {
                val returnTargetType = if (state.turn == CarromTurn.PLAYER_1) CarromPieceType.WHITE else CarromPieceType.BLACK
                finalPieces.indexOfFirst { it.type == returnTargetType && it.isPocketed }
            }
            if (pocketedIndex != -1) {
                finalPieces[pocketedIndex] = finalPieces[pocketedIndex].copy(
                    x = 0f,
                    y = if (state.turn == CarromTurn.PLAYER_1) 0.12f else -0.12f,
                    vx = 0f,
                    vy = 0f,
                    isPocketed = false,
                    animScale = 1.0f,
                    pocketId = -1
                )
                if (state.turn == CarromTurn.PLAYER_1) {
                    p1ScoreDelta -= 10
                    p1CountDelta -= 1
                } else {
                    p2ScoreDelta -= 10
                    p2CountDelta -= 1
                }
            }
        }

        // Check Round Over condition (mode-aware)
        val remainingWhite = finalPieces.count { it.type == CarromPieceType.WHITE && !it.isPocketed }
        val remainingBlack = finalPieces.count { it.type == CarromPieceType.BLACK && !it.isPocketed }
        val queenOnBoard = finalPieces.any { it.type == CarromPieceType.QUEEN && !it.isPocketed }
        val totalP1 = (state.player1Score + p1ScoreDelta).coerceAtLeast(0)
        val totalP2 = (state.player2Score + p2ScoreDelta).coerceAtLeast(0)

        val isGameOver = when (state.mode) {
            CarromMode.FREESTYLE ->
                totalP1 >= FREESTYLE_WIN_SCORE || totalP2 >= FREESTYLE_WIN_SCORE || (remainingWhite + remainingBlack == 0)
            CarromMode.DISC_POOL ->
                remainingWhite == 0 || remainingBlack == 0
            CarromMode.CLASSIC ->
                remainingWhite == 0 || remainingBlack == 0 || (remainingWhite + remainingBlack <= 1 && !queenOnBoard)
        }
        if (isGameOver) {
            val winner = when {
                state.mode == CarromMode.DISC_POOL && remainingWhite == 0 -> CarromTurn.PLAYER_1
                state.mode == CarromMode.DISC_POOL && remainingBlack == 0 -> CarromTurn.PLAYER_2
                totalP1 > totalP2 -> CarromTurn.PLAYER_1
                totalP2 > totalP1 -> CarromTurn.PLAYER_2
                else -> if (remainingWhite == 0) CarromTurn.PLAYER_1 else CarromTurn.PLAYER_2
            }
            return state.copy(
                pieces = finalPieces,
                phase = CarromPhase.ROUND_OVER,
                winner = winner,
                player1Score = totalP1,
                player2Score = totalP2,
                player1PocketedCount = (state.player1PocketedCount + p1CountDelta).coerceAtLeast(0),
                player2PocketedCount = (state.player2PocketedCount + p2CountDelta).coerceAtLeast(0),
                statusMessage = if (winner == CarromTurn.PLAYER_1) "Player 1 Wins the Match!" else "Player 2 / Bot Wins!",
                recentScoreToast = "Game Over • Champion Decided"
            )
        }

        // Determine next turn:
        // In carrom, pocketing your assigned piece or queen grants another shot unless a foul occurred!
        val extraTurn = (coinPocketed || queenPocketed) && !foulOccurred
        val nextTurn = if (extraTurn) state.turn else if (state.turn == CarromTurn.PLAYER_1) CarromTurn.PLAYER_2 else CarromTurn.PLAYER_1
        val nextBaselineY = if (nextTurn == CarromTurn.PLAYER_1) 0.65f else -0.65f

        val safeStrikerX = findNonOverlappingBaselineX(finalPieces, 0f, nextBaselineY)
        // Reset striker on baseline for next turn
        finalPieces = finalPieces.map { p ->
            if (p.type == CarromPieceType.STRIKER) {
                p.copy(
                    x = safeStrikerX,
                    y = nextBaselineY,
                    vx = 0f,
                    vy = 0f,
                    isPocketed = false,
                    animScale = 1.0f,
                    pocketId = -1
                )
            } else p
        }.toMutableList()

        val nextStatus = when {
            newQueenStatus == QueenStatus.POCKETED_PENDING_COVER ->
                "${if (nextTurn == CarromTurn.PLAYER_1) "Player 1" else "Player 2"} • Pocket a coin to Cover Queen!"
            extraTurn -> "${if (nextTurn == CarromTurn.PLAYER_1) "Player 1" else "Player 2"} Continues • Extra Turn!"
            nextTurn == CarromTurn.PLAYER_1 -> "Player 1's Turn • Aim & Strike"
            state.isVsBot -> "Smart Bot Thinking..."
            else -> "Player 2's Turn • Aim & Strike"
        }

        return state.copy(
            pieces = finalPieces,
            turn = nextTurn,
            phase = CarromPhase.AIMING,
            strikerBaselineX = safeStrikerX,
            strikerBaselineY = nextBaselineY,
            coinPocketedThisTurn = false,
            queenPocketedThisTurn = false,
            foulOccurredThisTurn = false,
            player1Score = (state.player1Score + p1ScoreDelta).coerceAtLeast(0),
            player2Score = (state.player2Score + p2ScoreDelta).coerceAtLeast(0),
            player1PocketedCount = (state.player1PocketedCount + p1CountDelta).coerceAtLeast(0),
            player2PocketedCount = (state.player2PocketedCount + p2CountDelta).coerceAtLeast(0),
            queenStatus = newQueenStatus,
            queenPendingCoverBy = newQueenPendingBy,
            statusMessage = nextStatus,
            recentScoreToast = scoreToast
        )
    }
}

object CarromBotAi {
    data class BotShot(
        val baselineX: Float,
        val impulseX: Float,
        val impulseY: Float
    )

    fun computeBotShot(state: CarromGameState, accuracyPercent: Int): Pair<Float, CarromBotAiOffset> {
        val shot = evaluateBestShot(state, accuracyPercent)
        return shot.baselineX to CarromBotAiOffset(shot.impulseX, shot.impulseY)
    }

    private data class CandidateShot(
        val baselineX: Float,
        val impulseX: Float,
        val impulseY: Float,
        val heuristicScore: Float,
        val targetPieceId: Int,
        val targetPocketId: Int
    )

    private val BASELINE_SCAN_SPOTS = FloatArray(19) { idx ->
        (-0.54f + idx * 0.06f).coerceIn(-0.56f, 0.56f)
    }

    private fun evaluateBestShot(state: CarromGameState, accuracyPercent: Int): BotShot {
        val legalPieces = state.pieces.filter {
            !it.isPocketed && it.pocketId == -1 && when (state.mode) {
                CarromMode.FREESTYLE -> it.type != CarromPieceType.STRIKER
                CarromMode.DISC_POOL -> it.type == CarromPieceType.BLACK
                CarromMode.CLASSIC -> (it.type == CarromPieceType.BLACK || it.type == CarromPieceType.QUEEN)
            }
        }
        if (legalPieces.isEmpty()) return BotShot(0f, 0f, 0.42f)

        val baselineY = -0.65f // Bot baseline is at top
        val needQueenCover = state.queenStatus == QueenStatus.POCKETED_PENDING_COVER &&
            state.queenPendingCoverBy == CarromTurn.PLAYER_2
        val blackCountLeft = state.pieces.count { !it.isPocketed && it.pocketId == -1 && it.type == CarromPieceType.BLACK }

        val candidates = mutableListOf<CandidateShot>()

        for (targetPiece in legalPieces) {
            // In Classic mode, cannot pocket last Black coin while Queen is still on the board
            if (state.mode == CarromMode.CLASSIC &&
                targetPiece.type == CarromPieceType.BLACK &&
                blackCountLeft <= 1 &&
                state.queenStatus == QueenStatus.ON_BOARD
            ) {
                continue
            }

            for (pocket in CarromEngine.POCKETS) {
                val pDx = targetPiece.x - pocket.x
                val pDy = targetPiece.y - pocket.y
                val pDist = sqrt(pDx * pDx + pDy * pDy).coerceAtLeast(0.01f)

                val contactDist = targetPiece.radius + 0.082f
                val ghostX = targetPiece.x + (pDx / pDist) * contactDist
                val ghostY = targetPiece.y + (pDy / pDist) * contactDist

                if (abs(ghostX) > 0.82f || abs(ghostY) > 0.82f) continue

                val spotSet = LinkedHashSet<Float>(22)
                spotSet.add(ghostX.coerceIn(-0.56f, 0.56f))
                spotSet.add((ghostX - 0.14f).coerceIn(-0.56f, 0.56f))
                spotSet.add((ghostX + 0.14f).coerceIn(-0.56f, 0.56f))
                for (s in BASELINE_SCAN_SPOTS) spotSet.add(s)

                for (bx in spotSet) {
                    val sDx = ghostX - bx
                    val sDy = ghostY - baselineY
                    val sDist = sqrt(sDx * sDx + sDy * sDy).coerceAtLeast(0.01f)

                    // 1. Direct cut shot alignment
                    val dot = ((sDx / sDist) * (-pDx / pDist)) + ((sDy / sDist) * (-pDy / pDist))
                    if (dot >= 0.36f) {
                        val strikerBlocked = state.pieces.any { other ->
                            other.id != targetPiece.id && !other.isPocketed && other.pocketId == -1 &&
                                other.type != CarromPieceType.STRIKER &&
                                pointNearSegment(other.x, other.y, bx, baselineY, ghostX, ghostY, 0.130f)
                        }
                        val coinBlocked = state.pieces.any { other ->
                            other.id != targetPiece.id && !other.isPocketed && other.pocketId == -1 &&
                                other.type != CarromPieceType.STRIKER &&
                                pointNearSegment(other.x, other.y, targetPiece.x, targetPiece.y, pocket.x, pocket.y, 0.105f)
                        }

                        val valueBonus = when {
                            needQueenCover && targetPiece.type == CarromPieceType.BLACK -> 4.2f
                            targetPiece.type == CarromPieceType.QUEEN && !needQueenCover && blackCountLeft >= 1 -> 3.6f
                            state.mode == CarromMode.FREESTYLE && targetPiece.type == CarromPieceType.QUEEN -> 3.8f
                            state.mode == CarromMode.FREESTYLE && targetPiece.type == CarromPieceType.WHITE -> 2.4f
                            else -> 1.8f
                        }
                        val scratchRisk = if (sDy < 0.04f && abs(bx) > 0.42f) 2.2f else if (sDy < 0f) 0.9f else 0f

                        val hScore = dot * 5.6f + valueBonus - (pDist * 1.35f + sDist * 0.95f) -
                            (if (strikerBlocked) 4.2f else 0f) - (if (coinBlocked) 3.8f else 0f) - scratchRisk

                        val aimAngle = atan2(sDy, sDx)
                        val idealSpeed = ((0.30f + pDist * 0.16f + sDist * 0.13f) / dot.coerceAtLeast(0.55f))
                            .coerceIn(0.32f, CarromEngine.MAX_IMPULSE * 0.97f)

                        candidates += CandidateShot(
                            baselineX = bx,
                            impulseX = idealSpeed * cos(aimAngle),
                            impulseY = idealSpeed * sin(aimAngle),
                            heuristicScore = hScore,
                            targetPieceId = targetPiece.id,
                            targetPocketId = pocket.id
                        )
                    }
                }

                // 2. 1-Cushion Rebound / Bank Shot for coins sitting above the bot's baseline or blocked directly
                if (pocket.y < 0f && targetPiece.y < 0.15f) {
                    val bounceWallY = CarromEngine.BOARD_BOUND - 0.082f
                    val mirroredGhostY = 2f * bounceWallY - ghostY
                    val bx = (ghostX * 0.5f).coerceIn(-0.52f, 0.52f)
                    val bDx = ghostX - bx
                    val bDy = mirroredGhostY - baselineY
                    val bDist = sqrt(bDx * bDx + bDy * bDy).coerceAtLeast(0.01f)
                    val aimAngle = atan2(bDy, bDx)
                    val speed = (CarromEngine.MAX_IMPULSE * 0.95f).coerceAtMost(0.35f + bDist * 0.11f)
                    candidates += CandidateShot(
                        baselineX = bx,
                        impulseX = speed * cos(aimAngle),
                        impulseY = speed * sin(aimAngle),
                        heuristicScore = 1.6f - pDist,
                        targetPieceId = targetPiece.id,
                        targetPocketId = pocket.id
                    )
                }
            }
        }

        // 3. High-power Cluster Break shot when coins are tightly grouped near the center
        val centerCluster = legalPieces.minByOrNull { it.x * it.x + it.y * it.y }
        if (centerCluster != null) {
            val bx = (centerCluster.x * 0.35f).coerceIn(-0.45f, 0.45f)
            val aimAngle = atan2(centerCluster.y - baselineY, centerCluster.x - bx)
            val breakSpeed = CarromEngine.MAX_IMPULSE * 0.96f
            candidates += CandidateShot(
                baselineX = bx,
                impulseX = breakSpeed * cos(aimAngle),
                impulseY = breakSpeed * sin(aimAngle),
                heuristicScore = 1.2f,
                targetPieceId = centerCluster.id,
                targetPocketId = -1
            )
        }

        if (candidates.isEmpty()) {
            val fallbackPiece = legalPieces.first()
            val bx = fallbackPiece.x.coerceIn(-0.48f, 0.48f)
            val aimAngle = atan2(fallbackPiece.y - baselineY, fallbackPiece.x - bx)
            val speed = 0.48f
            return BotShot(bx, speed * cos(aimAngle), speed * sin(aimAngle))
        }

        // Sort by heuristic and run fast-forward physics verification on the top 10 candidate lines
        val topCandidates = candidates
            .sortedByDescending { it.heuristicScore }
            .distinctBy { "${(it.baselineX * 20).toInt()}_${it.targetPieceId}_${it.targetPocketId}" }
            .take(16)

        var bestVerifiedShot: BotShot? = null
        var bestVerifiedScore = -1e9f
        val baseBotCount = state.player2PocketedCount
        val basePlayerCount = state.player1PocketedCount
        val baseBotScore = state.player2Score

        for (cand in topCandidates) {
            // Test 2 power variations around the candidate speed
            val baseSpeed = sqrt(cand.impulseX * cand.impulseX + cand.impulseY * cand.impulseY).coerceAtLeast(0.1f)
            val dirX = cand.impulseX / baseSpeed
            val dirY = cand.impulseY / baseSpeed

            for (mult in floatArrayOf(0.88f, 1.0f, 1.12f)) {
                val testSpeed = (baseSpeed * mult).coerceIn(0.30f, CarromEngine.MAX_IMPULSE * 0.98f)
                val ix = dirX * testSpeed
                val iy = dirY * testSpeed

                val simScore = simulateCandidateOutcome(
                    initialState = state,
                    cand = cand.copy(impulseX = ix, impulseY = iy),
                    baseBotCount = baseBotCount,
                    basePlayerCount = basePlayerCount,
                    baseBotScore = baseBotScore
                )
                if (simScore > bestVerifiedScore) {
                    bestVerifiedScore = simScore
                    bestVerifiedShot = BotShot(cand.baselineX, ix, iy)
                }
            }
        }

        val chosen = bestVerifiedShot ?: topCandidates.first().let {
            BotShot(it.baselineX, it.impulseX, it.impulseY)
        }

        // Apply minimal accuracy jitter (at 95%+ accuracy, bot has razor-sharp pro precision)
        val acc = accuracyPercent.coerceIn(70, 100)
        val maxJitter = ((100 - acc).coerceAtLeast(0)) * 0.00030f
        if (maxJitter <= 0.0001f) return chosen

        val speed = sqrt(chosen.impulseX * chosen.impulseX + chosen.impulseY * chosen.impulseY)
        val angle = atan2(chosen.impulseY, chosen.impulseX) +
            (((Math.random() - 0.5) * 2.0) * maxJitter).toFloat()
        return BotShot(
            baselineX = chosen.baselineX,
            impulseX = speed * cos(angle),
            impulseY = speed * sin(angle)
        )
    }

    private fun simulateCandidateOutcome(
        initialState: CarromGameState,
        cand: CandidateShot,
        baseBotCount: Int,
        basePlayerCount: Int,
        baseBotScore: Int
    ): Float {
        var sim = CarromEngine.setStrikerBaselineX(
            initialState.copy(turn = CarromTurn.PLAYER_2, phase = CarromPhase.AIMING),
            cand.baselineX
        )
        sim = CarromEngine.shootStriker(sim, cand.impulseX, cand.impulseY)
        var steps = 0
        while (sim.phase == CarromPhase.MOVING && steps < 220) {
            sim = CarromEngine.updatePhysics(sim, 0.016f)
            steps++
        }

        var totalScore = cand.heuristicScore
        val gainedBotCoins = sim.player2PocketedCount - baseBotCount
        val gainedOpponentCoins = sim.player1PocketedCount - basePlayerCount
        val gainedScore = sim.player2Score - baseBotScore

        if (sim.foulOccurredThisTurn) {
            totalScore -= 85f
        }
        if (gainedBotCoins > 0) {
            totalScore += gainedBotCoins * 65f
        }
        if (gainedScore > 0) {
            totalScore += gainedScore * 2.5f
        }
        if (sim.queenStatus == QueenStatus.COVERED_BY_P2 && initialState.queenStatus != QueenStatus.COVERED_BY_P2) {
            totalScore += 95f
        } else if (sim.queenStatus == QueenStatus.POCKETED_PENDING_COVER && sim.queenPendingCoverBy == CarromTurn.PLAYER_2) {
            totalScore += 48f
        }
        if (gainedOpponentCoins > 0 && initialState.mode != CarromMode.FREESTYLE) {
            totalScore -= gainedOpponentCoins * 42f
        }
        if (sim.turn == CarromTurn.PLAYER_2 && !sim.foulOccurredThisTurn) {
            // Bot keeps its turn!
            totalScore += 40f
        }

        // Reward leaving target coin closer to its target pocket even if it didn't sink
        val afterTarget = sim.pieces.firstOrNull { it.id == cand.targetPieceId }
        val pocket = CarromEngine.POCKETS.firstOrNull { it.id == cand.targetPocketId }
        if (afterTarget != null && !afterTarget.isPocketed && pocket != null) {
            val d = sqrt((afterTarget.x - pocket.x) * (afterTarget.x - pocket.x) + (afterTarget.y - pocket.y) * (afterTarget.y - pocket.y))
            totalScore += (1.5f - d).coerceAtLeast(0f) * 4.0f
        }
        return totalScore
    }

    private fun pointNearSegment(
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
        val dx = px - (ax + t * abx)
        val dy = py - (ay + t * aby)
        return (dx * dx + dy * dy) < (threshold * threshold)
    }
}

data class CarromBotAiOffset(val x: Float, val y: Float)
