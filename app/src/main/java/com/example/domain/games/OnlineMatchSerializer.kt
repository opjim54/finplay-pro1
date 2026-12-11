package com.example.domain.games

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Compact, deterministic state serialization for real-time Firestore online multiplayer
 * across FynPlay Pro arena games.
 */
object OnlineMatchSerializer {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ---- 1. LUDO ----
    @Serializable
    private data class LudoWire(
        val activeColors: List<String>,
        val tokens: Map<String, List<Int>>, // color -> 4 progress ints
        val turnIndex: Int,
        val phase: String,
        val diceValue: Int,
        val consecutiveSixes: Int,
        val winner: String? = null,
        val statusLog: String = ""
    )

    fun encodeLudo(state: LudoGameState): String {
        val wire = LudoWire(
            activeColors = state.activeColors.map { it.name },
            tokens = state.tokens.mapKeys { it.key.name }.mapValues { (_, list) ->
                list.sortedBy { it.index }.map { it.progress }
            },
            turnIndex = state.turnIndex,
            phase = state.phase.name,
            diceValue = state.diceValue,
            consecutiveSixes = state.consecutiveSixes,
            winner = state.winner?.name,
            statusLog = state.statusLog.take(180)
        )
        return json.encodeToString(wire)
    }

    fun decodeLudo(payload: String): LudoGameState? = runCatching {
        val wire = json.decodeFromString<LudoWire>(payload)
        val colors = wire.activeColors.mapNotNull { runCatching { LudoColor.valueOf(it) }.getOrNull() }
            .ifEmpty { listOf(LudoColor.RED, LudoColor.YELLOW) }
        val tokenMap = colors.associateWith { color ->
            val progresses = wire.tokens[color.name] ?: listOf(-1, -1, -1, -1)
            (0..3).map { idx -> LudoToken(color = color, index = idx, progress = progresses.getOrElse(idx) { -1 }) }
        }
        LudoGameState(
            activeColors = colors,
            botColors = emptySet(),
            tokens = tokenMap,
            turnIndex = wire.turnIndex.coerceIn(0, colors.lastIndex),
            phase = runCatching { LudoPhase.valueOf(wire.phase) }.getOrDefault(LudoPhase.WAIT_ROLL),
            diceValue = wire.diceValue.coerceIn(1, 6),
            consecutiveSixes = wire.consecutiveSixes.coerceIn(0, 3),
            winner = wire.winner?.let { runCatching { LudoColor.valueOf(it) }.getOrNull() },
            statusLog = wire.statusLog
        )
    }.getOrNull()

    // ---- 2. CHESS ----
    @Serializable
    private data class ChessWire(
        val boardCodes: List<String>, // 64 strings: "" or "WP", "BK", etc.
        val turn: String,
        val wK: Boolean,
        val wQ: Boolean,
        val bK: Boolean,
        val bQ: Boolean,
        val ep: Int? = null,
        val halfMove: Int = 0,
        val fullMove: Int = 1,
        val lastFrom: Int? = null,
        val lastTo: Int? = null,
        val outcome: String = ChessOutcome.ONGOING.name,
        val inCheck: Boolean = false,
        val capturedW: List<String> = emptyList(),
        val capturedB: List<String> = emptyList()
    )

    private fun encodePiece(piece: ChessPiece?): String {
        if (piece == null) return ""
        val c = if (piece.color == PieceColor.WHITE) "W" else "B"
        val t = when (piece.type) {
            PieceType.PAWN -> "P"
            PieceType.KNIGHT -> "N"
            PieceType.BISHOP -> "B"
            PieceType.ROOK -> "R"
            PieceType.QUEEN -> "Q"
            PieceType.KING -> "K"
        }
        return "$c$t"
    }

    private fun decodePiece(code: String): ChessPiece? {
        if (code.length != 2) return null
        val color = when (code[0]) {
            'W' -> PieceColor.WHITE
            'B' -> PieceColor.BLACK
            else -> return null
        }
        val type = when (code[1]) {
            'P' -> PieceType.PAWN
            'N' -> PieceType.KNIGHT
            'B' -> PieceType.BISHOP
            'R' -> PieceType.ROOK
            'Q' -> PieceType.QUEEN
            'K' -> PieceType.KING
            else -> return null
        }
        return ChessPiece(color, type)
    }

    fun encodeChess(state: ChessGameState): String {
        val wire = ChessWire(
            boardCodes = state.board.map(::encodePiece),
            turn = state.turn.name,
            wK = state.castling.whiteKingSide,
            wQ = state.castling.whiteQueenSide,
            bK = state.castling.blackKingSide,
            bQ = state.castling.blackQueenSide,
            ep = state.enPassantTarget,
            halfMove = state.halfMoveClock,
            fullMove = state.fullMoveNumber,
            lastFrom = state.lastMove?.from,
            lastTo = state.lastMove?.to,
            outcome = state.outcome.name,
            inCheck = state.inCheck,
            capturedW = state.capturedWhite.map(::encodePiece),
            capturedB = state.capturedBlack.map(::encodePiece)
        )
        return json.encodeToString(wire)
    }

    fun decodeChess(payload: String): ChessGameState? = runCatching {
        val wire = json.decodeFromString<ChessWire>(payload)
        if (wire.boardCodes.size != 64) return null
        ChessGameState(
            board = wire.boardCodes.map(::decodePiece),
            turn = runCatching { PieceColor.valueOf(wire.turn) }.getOrDefault(PieceColor.WHITE),
            castling = CastlingRights(wire.wK, wire.wQ, wire.bK, wire.bQ),
            enPassantTarget = wire.ep,
            halfMoveClock = wire.halfMove,
            fullMoveNumber = wire.fullMove,
            capturedWhite = wire.capturedW.mapNotNull(::decodePiece),
            capturedBlack = wire.capturedB.mapNotNull(::decodePiece),
            lastMove = if (wire.lastFrom != null && wire.lastTo != null) ChessMove(wire.lastFrom, wire.lastTo) else null,
            outcome = runCatching { ChessOutcome.valueOf(wire.outcome) }.getOrDefault(ChessOutcome.ONGOING),
            inCheck = wire.inCheck
        )
    }.getOrNull()

    // ---- 3. SHOLO GUTI (16 BEADS) ----
    @Serializable
    private data class SholoGutiWire(
        val board: String, // 37 chars: '.', 'R', 'G'
        val turn: String,
        val chainedNodeId: Int? = null,
        val lastFrom: Int? = null,
        val lastTo: Int? = null,
        val lastCap: Int? = null,
        val rubyCaptured: Int = 0,
        val goldCaptured: Int = 0,
        val movesWithoutCapture: Int = 0,
        val turnSequence: Int = 0,
        val outcome: String = SholoGutiOutcome.ONGOING.name,
        val statusLog: String = ""
    )

    fun encodeSholoGuti(state: SholoGutiState): String {
        val sb = StringBuilder(SholoGutiEngine.NODE_COUNT)
        state.board.forEach { p ->
            sb.append(
                when (p) {
                    SholoGutiPlayer.RUBY -> 'R'
                    SholoGutiPlayer.GOLD -> 'G'
                    null -> '.'
                }
            )
        }
        val wire = SholoGutiWire(
            board = sb.toString(),
            turn = state.turn.name,
            chainedNodeId = state.chainedNodeId,
            lastFrom = state.lastMove?.from,
            lastTo = state.lastMove?.to,
            lastCap = state.lastMove?.capturedNode,
            rubyCaptured = state.rubyCaptured,
            goldCaptured = state.goldCaptured,
            movesWithoutCapture = state.movesWithoutCapture,
            turnSequence = state.turnSequence,
            outcome = state.outcome.name,
            statusLog = state.statusLog.take(180)
        )
        return json.encodeToString(wire)
    }

    fun decodeSholoGuti(payload: String): SholoGutiState? = runCatching {
        val wire = json.decodeFromString<SholoGutiWire>(payload)
        if (wire.board.length != SholoGutiEngine.NODE_COUNT) return null
        val board = wire.board.map { ch ->
            when (ch) {
                'R' -> SholoGutiPlayer.RUBY
                'G' -> SholoGutiPlayer.GOLD
                else -> null
            }
        }
        SholoGutiState(
            board = board,
            turn = runCatching { SholoGutiPlayer.valueOf(wire.turn) }.getOrDefault(SholoGutiPlayer.RUBY),
            chainedNodeId = wire.chainedNodeId,
            lastMove = if (wire.lastFrom != null && wire.lastTo != null) {
                SholoGutiMove(wire.lastFrom, wire.lastTo, wire.lastCap)
            } else null,
            rubyCaptured = wire.rubyCaptured,
            goldCaptured = wire.goldCaptured,
            movesWithoutCapture = wire.movesWithoutCapture,
            turnSequence = wire.turnSequence,
            outcome = runCatching { SholoGutiOutcome.valueOf(wire.outcome) }.getOrDefault(SholoGutiOutcome.ONGOING),
            statusLog = wire.statusLog
        )
    }.getOrNull()

    // ---- 7. CROWN CONQUEST 3D (3-HERO TACTICAL ARENA) ----
    @Serializable
    private data class ConquestHeroWire(
        val idx: Int = 0,
        val pos: Int = 0,
        val sh: Boolean = false
    )

    @Serializable
    private data class ConquestPlayerWire(
        val heroes: List<ConquestHeroWire> = emptyList(),
        val pts: Int = 0,
        val caps: Int = 0,
        val dash: Int = 1,
        val shield: Int = 1,
        val swap: Int = 1,
        val mines: Int = 2
    )

    @Serializable
    private data class SnakesWire(
        val p1: ConquestPlayerWire = ConquestPlayerWire(),
        val p2: ConquestPlayerWire = ConquestPlayerWire(),
        val turnIndex: Int = 0,
        val phase: String = SnakesPhase.WAIT_ROLL.name,
        val dieA: Int = 1,
        val dieB: Int = 1,
        val dashActive: Boolean = false,
        val plantedMines: Map<Int, Int> = emptyMap(),
        val winnerIdx: Int? = null,
        val winReason: String = "",
        val statusLog: String = "",
        val turnSequence: Int = 0
    )

    fun encodeSnakes(state: SnakesLaddersState): String {
        fun packPlayer(p: SnakesPlayer?): ConquestPlayerWire = if (p == null) {
            ConquestPlayerWire(
                heroes = listOf(ConquestHeroWire(0, 0, false), ConquestHeroWire(1, 0, false), ConquestHeroWire(2, 0, false))
            )
        } else {
            ConquestPlayerWire(
                heroes = p.heroes.map { ConquestHeroWire(it.tokenIndex, it.position, it.isShielded) },
                pts = p.crownPoints,
                caps = p.capturesMade,
                dash = p.dashCards,
                shield = p.shieldCards,
                swap = p.swapCards,
                mines = p.mineCards
            )
        }
        val wire = SnakesWire(
            p1 = packPlayer(state.players.getOrNull(0)),
            p2 = packPlayer(state.players.getOrNull(1)),
            turnIndex = state.currentTurnIndex,
            phase = state.phase.name,
            dieA = state.dieA,
            dieB = state.dieB,
            dashActive = state.activeDashBoost,
            plantedMines = state.plantedMines,
            winnerIdx = state.winner?.id,
            winReason = state.winReason.take(120),
            statusLog = state.statusLog.take(180),
            turnSequence = state.turnSequence
        )
        return json.encodeToString(wire)
    }

    fun decodeSnakes(payload: String, hostName: String = "Player 1", guestName: String = "Player 2"): SnakesLaddersState? = runCatching {
        val wire = json.decodeFromString<SnakesWire>(payload)
        fun unpackHeroes(list: List<ConquestHeroWire>): List<ConquestHero> {
            return if (list.size == 3) {
                list.mapIndexed { i, h -> ConquestHero(tokenIndex = i, position = h.pos.coerceIn(0, SnakesLaddersEngine.BOARD_SIZE), isShielded = h.sh) }
            } else {
                listOf(ConquestHero(0, 0), ConquestHero(1, 0), ConquestHero(2, 0))
            }
        }
        val p1 = SnakesPlayer(
            id = 0,
            name = hostName.ifBlank { "Player 1" },
            color = SnakesLaddersEngine.DEFAULT_COLORS[0],
            heroes = unpackHeroes(wire.p1.heroes),
            isBot = false,
            crownPoints = wire.p1.pts,
            capturesMade = wire.p1.caps,
            dashCards = wire.p1.dash,
            shieldCards = wire.p1.shield,
            swapCards = wire.p1.swap,
            mineCards = wire.p1.mines
        )
        val p2 = SnakesPlayer(
            id = 1,
            name = guestName.ifBlank { "Player 2" },
            color = SnakesLaddersEngine.DEFAULT_COLORS[1],
            heroes = unpackHeroes(wire.p2.heroes),
            isBot = false,
            crownPoints = wire.p2.pts,
            capturesMade = wire.p2.caps,
            dashCards = wire.p2.dash,
            shieldCards = wire.p2.shield,
            swapCards = wire.p2.swap,
            mineCards = wire.p2.mines
        )
        val list = listOf(p1, p2)
        val winner = wire.winnerIdx?.let { list.getOrNull(it) }
        val parsedPhase = if (winner != null) SnakesPhase.GAME_OVER else {
            runCatching { SnakesPhase.valueOf(wire.phase) }.getOrDefault(SnakesPhase.WAIT_ROLL)
        }
        SnakesLaddersState(
            players = list,
            currentTurnIndex = wire.turnIndex.coerceIn(0, 1),
            phase = parsedPhase,
            dieA = wire.dieA.coerceIn(1, 6),
            dieB = wire.dieB.coerceIn(1, 6),
            activeDashBoost = wire.dashActive,
            plantedMines = wire.plantedMines,
            winner = winner,
            winReason = wire.winReason,
            statusLog = wire.statusLog,
            isVsBot = false,
            turnSequence = wire.turnSequence
        )
    }.getOrNull()

    // ---- 8. CROWN CONNECT FOUR (7x6) ----
    @Serializable
    private data class ConnectFourWire(
        val board: String, // 42 chars: '.', 'S', 'C'
        val turn: String = ConnectFourDisc.SOLAR.name,
        val outcome: String = ConnectFourOutcome.ONGOING.name,
        val lastDrop: Int? = null,
        val winning: List<Int> = emptyList(),
        val moves: Int = 0
    )

    fun encodeConnectFour(state: ConnectFourState): String {
        val sb = StringBuilder(ConnectFourState.ROWS * ConnectFourState.COLS)
        state.board.forEach { disc ->
            sb.append(
                when (disc) {
                    ConnectFourDisc.SOLAR -> 'S'
                    ConnectFourDisc.CRIMSON -> 'C'
                    ConnectFourDisc.EMPTY -> '.'
                }
            )
        }
        return json.encodeToString(
            ConnectFourWire(
                board = sb.toString(),
                turn = state.turn.name,
                outcome = state.outcome.name,
                lastDrop = state.lastDropIndex,
                winning = state.winningCells.toList(),
                moves = state.moveCount
            )
        )
    }

    fun decodeConnectFour(payload: String): ConnectFourState? = runCatching {
        val wire = json.decodeFromString<ConnectFourWire>(payload)
        if (wire.board.length != ConnectFourState.ROWS * ConnectFourState.COLS) return null
        val board = wire.board.map { ch ->
            when (ch) {
                'S' -> ConnectFourDisc.SOLAR
                'C' -> ConnectFourDisc.CRIMSON
                else -> ConnectFourDisc.EMPTY
            }
        }
        ConnectFourState(
            board = board,
            turn = runCatching { ConnectFourDisc.valueOf(wire.turn) }.getOrDefault(ConnectFourDisc.SOLAR),
            outcome = runCatching { ConnectFourOutcome.valueOf(wire.outcome) }.getOrDefault(ConnectFourOutcome.ONGOING),
            lastDropIndex = wire.lastDrop,
            winningCells = wire.winning.toSet(),
            moveCount = wire.moves
        )
    }.getOrNull()

    // ---- 9. CARROM 3D ----
    @Serializable
    private data class CarromPieceWire(
        val id: Int,
        val t: String,
        val x: Float,
        val y: Float,
        val p: Boolean = false
    )

    @Serializable
    private data class CarromWire(
        val pieces: List<CarromPieceWire>,
        val turn: String = CarromTurn.PLAYER_1.name,
        val phase: String = CarromPhase.AIMING.name,
        val mode: String = CarromMode.CLASSIC.name,
        val baseX: Float = 0f,
        val baseY: Float = 0.65f,
        val qStatus: String = QueenStatus.ON_BOARD.name,
        val qPend: String? = null,
        val p1Score: Int = 0,
        val p2Score: Int = 0,
        val p1Cnt: Int = 0,
        val p2Cnt: Int = 0,
        val winner: String? = null,
        val msg: String = "",
        val shot: Int = 0
    )

    fun encodeCarrom(state: CarromGameState): String {
        val wire = CarromWire(
            pieces = state.pieces.map { piece ->
                CarromPieceWire(
                    id = piece.id,
                    t = piece.type.name,
                    x = (piece.x * 1000f).toInt() / 1000f,
                    y = (piece.y * 1000f).toInt() / 1000f,
                    p = piece.isPocketed
                )
            },
            turn = state.turn.name,
            phase = if (state.phase == CarromPhase.ROUND_OVER) CarromPhase.ROUND_OVER.name else CarromPhase.AIMING.name,
            mode = state.mode.name,
            baseX = (state.strikerBaselineX * 1000f).toInt() / 1000f,
            baseY = (state.strikerBaselineY * 1000f).toInt() / 1000f,
            qStatus = state.queenStatus.name,
            qPend = state.queenPendingCoverBy?.name,
            p1Score = state.player1Score,
            p2Score = state.player2Score,
            p1Cnt = state.player1PocketedCount,
            p2Cnt = state.player2PocketedCount,
            winner = state.winner?.name,
            msg = state.statusMessage.take(160),
            shot = state.shotNumber
        )
        return json.encodeToString(wire)
    }

    fun decodeCarrom(payload: String): CarromGameState? = runCatching {
        val wire = json.decodeFromString<CarromWire>(payload)
        if (wire.pieces.isEmpty()) return null
        val pieces = wire.pieces.map { pw ->
            val type = runCatching { CarromPieceType.valueOf(pw.t) }.getOrDefault(CarromPieceType.WHITE)
            CarromPiece(
                id = pw.id,
                type = type,
                x = pw.x,
                y = pw.y,
                vx = 0f,
                vy = 0f,
                isPocketed = pw.p,
                animScale = if (pw.p) 0f else 1f
            )
        }
        val turn = runCatching { CarromTurn.valueOf(wire.turn) }.getOrDefault(CarromTurn.PLAYER_1)
        val winner = wire.winner?.let { runCatching { CarromTurn.valueOf(it) }.getOrNull() }
        CarromGameState(
            pieces = pieces,
            turn = turn,
            phase = if (winner != null || wire.phase == CarromPhase.ROUND_OVER.name) CarromPhase.ROUND_OVER else CarromPhase.AIMING,
            mode = runCatching { CarromMode.valueOf(wire.mode) }.getOrDefault(CarromMode.CLASSIC),
            strikerBaselineX = wire.baseX,
            strikerBaselineY = wire.baseY,
            queenStatus = runCatching { QueenStatus.valueOf(wire.qStatus) }.getOrDefault(QueenStatus.ON_BOARD),
            queenPendingCoverBy = wire.qPend?.let { runCatching { CarromTurn.valueOf(it) }.getOrNull() },
            player1Score = wire.p1Score,
            player2Score = wire.p2Score,
            player1PocketedCount = wire.p1Cnt,
            player2PocketedCount = wire.p2Cnt,
            isVsBot = false,
            winner = winner,
            statusMessage = wire.msg,
            shotNumber = wire.shot
        )
    }.getOrNull()

    // ---- 10. 8-BALL POOL ----
    @Serializable
    private data class PoolBallWire(
        val n: Int,
        val x: Float,
        val y: Float,
        val p: Boolean = false
    )

    @Serializable
    private data class BallPoolWire(
        val balls: List<PoolBallWire>,
        val turn: String = PoolTurn.PLAYER_1.name,
        val phase: String = PoolPhase.AIMING.name,
        val p1Grp: String = PoolBallGroup.OPEN.name,
        val p2Grp: String = PoolBallGroup.OPEN.name,
        val p1Cnt: Int = 0,
        val p2Cnt: Int = 0,
        val winner: String? = null,
        val msg: String = "",
        val shot: Int = 0
    )

    fun encodeBallPool(state: BallPoolState): String {
        val wire = BallPoolWire(
            balls = state.balls.map { b ->
                PoolBallWire(
                    n = b.number,
                    x = (b.x * 1000f).toInt() / 1000f,
                    y = (b.y * 1000f).toInt() / 1000f,
                    p = b.isPocketed
                )
            },
            turn = state.turn.name,
            phase = when (state.phase) {
                PoolPhase.GAME_OVER -> PoolPhase.GAME_OVER.name
                PoolPhase.BALL_IN_HAND -> PoolPhase.BALL_IN_HAND.name
                else -> PoolPhase.AIMING.name
            },
            p1Grp = state.player1Group.name,
            p2Grp = state.player2Group.name,
            p1Cnt = state.player1Pocketed,
            p2Cnt = state.player2Pocketed,
            winner = state.winner?.name,
            msg = state.statusMessage.take(160),
            shot = state.shotNumber
        )
        return json.encodeToString(wire)
    }

    fun decodeBallPool(payload: String): BallPoolState? = runCatching {
        val wire = json.decodeFromString<BallPoolWire>(payload)
        if (wire.balls.isEmpty()) return null
        val balls = wire.balls.map { bw ->
            PoolBall(
                number = bw.n,
                x = bw.x,
                y = bw.y,
                vx = 0f,
                vy = 0f,
                isPocketed = bw.p,
                animScale = if (bw.p) 0f else 1f
            )
        }
        val winner = wire.winner?.let { runCatching { PoolTurn.valueOf(it) }.getOrNull() }
        val phase = when {
            winner != null -> PoolPhase.GAME_OVER
            else -> runCatching { PoolPhase.valueOf(wire.phase) }.getOrDefault(PoolPhase.AIMING)
        }
        BallPoolState(
            balls = balls,
            turn = runCatching { PoolTurn.valueOf(wire.turn) }.getOrDefault(PoolTurn.PLAYER_1),
            phase = phase,
            player1Group = runCatching { PoolBallGroup.valueOf(wire.p1Grp) }.getOrDefault(PoolBallGroup.OPEN),
            player2Group = runCatching { PoolBallGroup.valueOf(wire.p2Grp) }.getOrDefault(PoolBallGroup.OPEN),
            player1Pocketed = wire.p1Cnt,
            player2Pocketed = wire.p2Cnt,
            isVsBot = false,
            winner = winner,
            statusMessage = wire.msg,
            shotNumber = wire.shot
        )
    }.getOrNull()

    fun initialPayloadForGame(gameType: String): String = when (gameType) {
        "LUDO" -> encodeLudo(LudoEngine.newGame(playerCount = 2, playVsBot = false))
        "CHESS" -> encodeChess(ChessGameState())
        "SHOLO_GUTI" -> encodeSholoGuti(SholoGutiEngine.newGame())
        "SNAKES_LADDERS" -> encodeSnakes(SnakesLaddersEngine.newGame(playerCount = 2, playVsBot = false))
        "CONNECT_FOUR" -> encodeConnectFour(ConnectFourEngine.newGame())
        "CARROM" -> encodeCarrom(CarromEngine.newGame(isVsBot = false, mode = CarromMode.CLASSIC))
        "BALL_POOL" -> encodeBallPool(BallPoolEngine.newGame(isVsBot = false))
        "FRUIT_SLASH" -> "{\"mode\":\"ARCADE_BLITZ\",\"maxPlayers\":4,\"players\":[]}"
        "WAR_LAND" -> "{\"mode\":\"BATTLE_ROYALE\",\"maxPlayers\":20,\"players\":[]}"
        "STRIKE_ARENA" -> "{\"mode\":\"FFA\",\"mapId\":\"jungle_battlefield\",\"maxPlayers\":6,\"players\":[]}"
        "CAR_RACING" -> "{\"mode\":\"HIGHWAY_COMBAT\",\"distanceMeters\":5000,\"maxPlayers\":6,\"racers\":[]}"
        "BADMINTON" -> "{\"mode\":\"BADMINTON_SINGLES\",\"maxPlayers\":2}"
        "BADMINTON_DOUBLES" -> "{\"mode\":\"BADMINTON_DOUBLES\",\"maxPlayers\":4}"
        else -> "{}"
    }
}
