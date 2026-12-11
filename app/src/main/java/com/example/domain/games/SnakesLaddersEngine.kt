package com.example.domain.games

import kotlin.math.abs
import kotlin.random.Random

/**
 * Crown Conquest 3D — Strategic 3-Hero Relic Race & Capture Board Game
 *
 * Replaces the old single-token auto-move dice game with genuine turn-by-turn strategy:
 * - 8×8 (64-tile) Royal Arena where Tile 64 is the Crown Throne.
 * - Each player commands 3 Heroes (I, II, III).
 * - Each turn rolls Dual Tactical Dice (Die A & Die B), letting the player choose
 *   WHICH Hero to move AND WHICH tactical value to apply (Die A, Die B, or Sum A+B).
 * - Players also hold 3 Strategic Action Cards per match:
 *   - DASH (+2 extra range to snipe captures, bridges, or dodge traps)
 *   - SHIELD (Aegis protection against Lava Traps and enemy Captures)
 *   - SWAP (Tactical blink-swap with an unshielded enemy Hero)
 * - Win by crowning 2 of 3 Heroes on Tile 64 OR reaching 200 Crown Points first!
 */

enum class ConquestArenaTheme(val title: String, val subtitle: String) {
    OBSIDIAN_CITADEL("Obsidian Citadel", "Royal Gold & Onyx"),
    EMERALD_EMPIRE("Emerald Empire", "Jade Vault & Amber"),
    SOLAR_FORGE("Solar Forge", "Crimson & Sunfire")
}

enum class ConquestMode(val title: String) {
    TACTICAL("Tactical Cards"),
    PURE_STRATEGY("Pure Strategy")
}

enum class ConquestCardType(val emoji: String, val titleEn: String, val titleBn: String, val descEn: String) {
    DASH_PLUS_2("⚡", "+2 Dash", "+২ ড্যাশ", "Add +2 steps to your next move"),
    SHIELD_AEGIS("🛡️", "Aegis Shield", "শিল্ড", "Protect a Hero from Traps, Mines, Gate & Captures"),
    SWAP_BLINK("🌀", "Blink Swap", "সোয়াপ", "Swap tiles with an unshielded enemy Hero"),
    AMBUSH_MINE("💣", "Ambush Mine", "অ্যাম্বুশ মাইন", "Plant a hidden mine (-8 tiles & -15 pts on enemy)")
}

enum class DieDraftOption(val label: String) {
    DIE_A("Die A"),
    DIE_B("Die B"),
    SUM("A + B")
}

enum class MoveTacticTag(val emoji: String, val label: String) {
    THRONE("👑", "CROWN!"),
    CAPTURE("⚔️", "CAPTURE"),
    BRIDGE("🌉", "BRIDGE"),
    RELIC("💎", "RELIC"),
    SAFE("🛡️", "SAFE"),
    GATE("🏰", "GATE!"),
    TRAP("🔥", "TRAP"),
    ADVANCE("➔", "MOVE")
}

data class ConquestHero(
    val tokenIndex: Int, // 0, 1, 2 -> Roman I, II, III
    val position: Int = 0, // 0 = Base Camp, 1..63 = Arena, 64 = Crown Throne
    val isShielded: Boolean = false
) {
    val isCrowned: Boolean get() = position >= SnakesLaddersEngine.BOARD_SIZE
    val romanLabel: String get() = when (tokenIndex) {
        0 -> "I"
        1 -> "II"
        else -> "III"
    }
}

data class SnakesPlayer(
    val id: Int,
    val name: String,
    val color: Long,
    val heroes: List<ConquestHero> = listOf(
        ConquestHero(0, 0),
        ConquestHero(1, 0),
        ConquestHero(2, 0)
    ),
    val isBot: Boolean = false,
    val crownPoints: Int = 0,
    val capturesMade: Int = 0,
    val dashCards: Int = 1,
    val shieldCards: Int = 1,
    val swapCards: Int = 1,
    val mineCards: Int = 2
) {
    val crownedCount: Int get() = heroes.count { it.isCrowned }
    val leadPosition: Int get() = heroes.maxOfOrNull { it.position } ?: 0
    val totalProgress: Int get() = heroes.sumOf { it.position }
}

enum class SnakesPhase {
    WAIT_ROLL,
    CHOOSE_MOVE,
    GAME_OVER
}

data class ConquestMoveOption(
    val heroIndex: Int,
    val dieOption: DieDraftOption,
    val steps: Int,
    val fromPos: Int,
    val landingPos: Int,
    val finalPos: Int,
    val tag: MoveTacticTag,
    val capturesEnemy: Boolean = false,
    val triggersBridge: Boolean = false,
    val triggersTrap: Boolean = false,
    val triggersGate: Boolean = false,
    val collectsRelic: Boolean = false,
    val entersThrone: Boolean = false
)

data class SnakesLaddersState(
    val players: List<SnakesPlayer>,
    val currentTurnIndex: Int = 0,
    val phase: SnakesPhase = SnakesPhase.WAIT_ROLL,
    val dieA: Int = 1,
    val dieB: Int = 1,
    val activeDashBoost: Boolean = false,
    val pendingShieldSelect: Boolean = false,
    val pendingSwapSelect: Boolean = false,
    val pendingMineSelect: Boolean = false,
    val plantedMines: Map<Int, Int> = emptyMap(), // tile -> owner playerId (hidden from enemies!)
    val winner: SnakesPlayer? = null,
    val winReason: String = "",
    val statusLog: String = "Roll Dual Dice, plant hidden Mines, & breach the Iron Guardian Gate (Tile 56)!",
    val isVsBot: Boolean = true,
    val botAccuracy: Int = 88,
    val turnSequence: Int = 0,
    val mode: ConquestMode = ConquestMode.TACTICAL,
    val lastMovedPlayerId: Int? = null,
    val lastMovedHeroIndex: Int? = null,
    val lastFromPos: Int = 0,
    val lastToPos: Int = 0,
    val lastEventBanner: String = ""
) {
    val currentPlayer: SnakesPlayer
        get() = players[currentTurnIndex.coerceIn(0, players.lastIndex)]
}

object SnakesLaddersEngine {
    const val GRID_DIM = 8
    const val BOARD_SIZE = 64
    const val CROWN_HEROES_TO_WIN = 2
    const val CROWN_POINTS_TO_WIN = 260
    const val GUARDIAN_GATE_TILE = 56
    const val GUARDIAN_REPEL_STEPS = 5
    const val AMBUSH_MINE_KNOCKBACK = 8

    // Strategic Warp Bridges (reward accurate planning!)
    val WARP_BRIDGES: Map<Int, Int> = mapOf(
        5 to 20,
        14 to 31,
        26 to 43,
        38 to 55
    )

    // 6 Cursed Lava Traps — harsh knockbacks make reckless advances deadly!
    val LAVA_TRAPS: Map<Int, Int> = mapOf(
        15 to 7,
        19 to 11,
        29 to 18,
        34 to 25,
        47 to 36,
        59 to 46
    )

    // Fewer Safe Sanctuaries (4 only!) — intense mid-board PvP capture battles
    val SAFE_SANCTUARIES: Set<Int> = setOf(8, 24, 40, 48)

    // Crown Relic Shrines (+30 Crown Points + Aegis Shield)
    val RELIC_SHRINES: Set<Int> = setOf(12, 28, 44, 52)

    val CHECKPOINTS: List<Int> = listOf(0, 16, 32, 48)

    val DEFAULT_COLORS = listOf(
        0xFFE11D48L, // Royal Crimson
        0xFF0EA5E9L, // Sapphire Azure
        0xFF10B981L, // Imperial Emerald
        0xFFF59E0BL  // Solar Gold
    )

    fun newGame(
        playerCount: Int = 2,
        playVsBot: Boolean = true,
        botAccuracy: Int = 88,
        mode: ConquestMode = ConquestMode.TACTICAL,
        playerNames: List<String> = emptyList()
    ): SnakesLaddersState {
        val count = playerCount.coerceIn(2, 4)
        val startCards = if (mode == ConquestMode.TACTICAL) 1 else 0
        val startMines = if (mode == ConquestMode.TACTICAL) 2 else 0
        val players = List(count) { idx ->
            val isBot = playVsBot && idx > 0
            val defaultName = when {
                idx == 0 -> "You"
                isBot -> if (count == 2) "Iron Warlord Bot" else "Warlord $idx"
                else -> "Player ${idx + 1}"
            }
            SnakesPlayer(
                id = idx,
                name = playerNames.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: defaultName,
                color = DEFAULT_COLORS[idx % DEFAULT_COLORS.size],
                heroes = listOf(ConquestHero(0, 0), ConquestHero(1, 0), ConquestHero(2, 0)),
                isBot = isBot,
                crownPoints = 0,
                capturesMade = 0,
                dashCards = startCards,
                shieldCards = startCards,
                swapCards = startCards,
                mineCards = startMines
            )
        }
        return SnakesLaddersState(
            players = players,
            currentTurnIndex = 0,
            phase = SnakesPhase.WAIT_ROLL,
            dieA = 1,
            dieB = 1,
            plantedMines = emptyMap(),
            statusLog = "${players[0].name}'s turn — roll Dual Dice, plant Mines & breach Gate #56!",
            isVsBot = playVsBot,
            botAccuracy = botAccuracy.coerceIn(10, 100),
            mode = mode
        )
    }

    /**
     * Rolls the Dual Tactical Dice and transitions to CHOOSE_MOVE so the player actively
     * picks which Hero (I, II, or III) and which Die value (Die A, Die B, or A+B) to play.
     */
    fun rollDice(
        state: SnakesLaddersState,
        forcedDieA: Int? = null,
        forcedDieB: Int? = null
    ): SnakesLaddersState {
        if (state.phase != SnakesPhase.WAIT_ROLL) return state
        val a = (forcedDieA ?: Random.nextInt(1, 7)).coerceIn(1, 6)
        val b = (forcedDieB ?: Random.nextInt(1, 7)).coerceIn(1, 6)
        val rolledState = state.copy(
            dieA = a,
            dieB = b,
            phase = SnakesPhase.CHOOSE_MOVE,
            pendingShieldSelect = false,
            pendingSwapSelect = false,
            pendingMineSelect = false,
            lastEventBanner = if (a == b) "DOUBLES $a+$b • BONUS TURN!" else "",
            statusLog = "${state.currentPlayer.name} rolled [$a] & [$b] (Sum ${a + b}). Pick a Hero & Move!"
        )
        // Edge case: if literally zero legal moves exist (e.g., all uncrowned heroes at 63 and smallest roll > 1)
        val legal = legalMoves(rolledState)
        return if (legal.isEmpty()) {
            val nextIdx = (state.currentTurnIndex + 1) % state.players.size
            rolledState.copy(
                currentTurnIndex = nextIdx,
                phase = SnakesPhase.WAIT_ROLL,
                activeDashBoost = false,
                turnSequence = state.turnSequence + 1,
                statusLog = "${state.currentPlayer.name} had no exact Throne move on [$a,$b]. ${state.players[nextIdx].name}'s turn."
            )
        } else {
            rolledState
        }
    }

    /**
     * Activates the +2 Dash Card for the current CHOOSE_MOVE turn.
     */
    fun activateDashCard(state: SnakesLaddersState): SnakesLaddersState {
        if (state.phase != SnakesPhase.CHOOSE_MOVE || state.activeDashBoost) return state
        val cur = state.currentPlayer
        if (cur.dashCards <= 0) return state
        val updatedPlayers = state.players.mapIndexed { idx, p ->
            if (idx == state.currentTurnIndex) p.copy(dashCards = p.dashCards - 1) else p
        }
        return state.copy(
            players = updatedPlayers,
            activeDashBoost = true,
            pendingShieldSelect = false,
            pendingSwapSelect = false,
            lastEventBanner = "⚡ +2 DASH ACTIVE!",
            statusLog = "${cur.name} activated ⚡ +2 Dash! Every die option now gains +2 steps."
        )
    }

    /**
     * Applies the Aegis Shield Card to one of the current player's uncrowned Heroes.
     */
    fun applyShieldCard(state: SnakesLaddersState, heroIndex: Int): SnakesLaddersState {
        if (state.phase == SnakesPhase.GAME_OVER) return state
        val cur = state.currentPlayer
        if (cur.shieldCards <= 0) return state
        val hero = cur.heroes.getOrNull(heroIndex) ?: return state
        if (hero.isCrowned || hero.isShielded) return state

        val updatedPlayers = state.players.mapIndexed { idx, p ->
            if (idx == state.currentTurnIndex) {
                p.copy(
                    shieldCards = p.shieldCards - 1,
                    heroes = p.heroes.map { h ->
                        if (h.tokenIndex == heroIndex) h.copy(isShielded = true) else h
                    }
                )
            } else p
        }
        return state.copy(
            players = updatedPlayers,
            pendingShieldSelect = false,
            lastEventBanner = "🛡️ HERO ${hero.romanLabel} SHIELDED!",
            statusLog = "${cur.name} shielded Hero ${hero.romanLabel} against Lava Traps & Captures!"
        )
    }

    /**
     * Executes a tactical Blink Swap between one of current player's active heroes and an
     * unshielded opponent hero on the board (tiles 1..63).
     */
    fun applySwapCard(
        state: SnakesLaddersState,
        myHeroIndex: Int,
        enemyPlayerId: Int,
        enemyHeroIndex: Int
    ): SnakesLaddersState {
        if (state.phase == SnakesPhase.GAME_OVER) return state
        val cur = state.currentPlayer
        if (cur.swapCards <= 0 || enemyPlayerId == cur.id) return state
        val myHero = cur.heroes.getOrNull(myHeroIndex) ?: return state
        val enemy = state.players.firstOrNull { it.id == enemyPlayerId } ?: return state
        val enemyHero = enemy.heroes.getOrNull(enemyHeroIndex) ?: return state

        if (myHero.isCrowned || enemyHero.isCrowned) return state
        if (enemyHero.position <= 0 || enemyHero.isShielded) return state

        val myOldPos = myHero.position
        val enemyOldPos = enemyHero.position

        val updatedPlayers = state.players.map { p ->
            when (p.id) {
                cur.id -> p.copy(
                    swapCards = p.swapCards - 1,
                    heroes = p.heroes.map { h ->
                        if (h.tokenIndex == myHeroIndex) h.copy(position = enemyOldPos) else h
                    }
                )
                enemy.id -> p.copy(
                    heroes = p.heroes.map { h ->
                        if (h.tokenIndex == enemyHeroIndex) h.copy(position = myOldPos) else h
                    }
                )
                else -> p
            }
        }
        return state.copy(
            players = updatedPlayers,
            pendingSwapSelect = false,
            lastEventBanner = "🌀 BLINK SWAP! Tile $myOldPos ⇄ Tile $enemyOldPos",
            statusLog = "${cur.name}'s Hero ${myHero.romanLabel} swapped with ${enemy.name}'s Hero ${enemyHero.romanLabel}!"
        )
    }

    fun toggleShieldPicker(state: SnakesLaddersState): SnakesLaddersState {
        if (state.currentPlayer.shieldCards <= 0 || state.phase == SnakesPhase.GAME_OVER) return state
        return state.copy(
            pendingShieldSelect = !state.pendingShieldSelect,
            pendingSwapSelect = false,
            pendingMineSelect = false
        )
    }

    fun toggleSwapPicker(state: SnakesLaddersState): SnakesLaddersState {
        if (state.currentPlayer.swapCards <= 0 || state.phase == SnakesPhase.GAME_OVER) return state
        val hasTarget = state.players.any { p ->
            p.id != state.currentPlayer.id && p.heroes.any { it.position in 1 until BOARD_SIZE && !it.isShielded }
        }
        if (!hasTarget) {
            return state.copy(statusLog = "No unshielded enemy Hero on the board to swap with!")
        }
        return state.copy(
            pendingSwapSelect = !state.pendingSwapSelect,
            pendingShieldSelect = false,
            pendingMineSelect = false
        )
    }

    fun toggleMinePicker(state: SnakesLaddersState): SnakesLaddersState {
        if (state.currentPlayer.mineCards <= 0 || state.phase == SnakesPhase.GAME_OVER) return state
        return state.copy(
            pendingMineSelect = !state.pendingMineSelect,
            pendingShieldSelect = false,
            pendingSwapSelect = false
        )
    }

    fun canPlantMineAt(state: SnakesLaddersState, tile: Int): Boolean {
        if (tile !in 4..62) return false
        if (tile == GUARDIAN_GATE_TILE || tile in SAFE_SANCTUARIES || tile in WARP_BRIDGES || tile in LAVA_TRAPS || tile in RELIC_SHRINES) {
            return false
        }
        if (tile in state.plantedMines) return false
        // Don't plant directly underneath a hero already occupying the tile
        if (state.players.any { p -> p.heroes.any { it.position == tile } }) return false
        return true
    }

    /**
     * Plants a hidden Ambush Mine on [tile]. Enemy Heroes stepping on it without Aegis Shield
     * are blasted back 8 tiles, lose 15 Crown Points, and award +20 Ambush Points to the owner!
     */
    fun plantAmbushMine(state: SnakesLaddersState, tile: Int): SnakesLaddersState {
        if (state.phase == SnakesPhase.GAME_OVER) return state
        val cur = state.currentPlayer
        if (cur.mineCards <= 0 || !canPlantMineAt(state, tile)) return state
        val updatedPlayers = state.players.mapIndexed { idx, p ->
            if (idx == state.currentTurnIndex) p.copy(mineCards = p.mineCards - 1) else p
        }
        val nextMines = state.plantedMines.toMutableMap().apply { put(tile, cur.id) }
        val banner = if (cur.isBot) "💣 ENEMY PLANTED A HIDDEN MINE!" else "💣 HIDDEN AMBUSH MINE SET ON #$tile!"
        val log = if (cur.isBot) {
            "${cur.name} secretly armed an Ambush Mine somewhere in the Citadel!"
        } else {
            "${cur.name} planted a hidden Ambush Mine on Tile #$tile (invisible to rivals)!"
        }
        return state.copy(
            players = updatedPlayers,
            plantedMines = nextMines,
            pendingMineSelect = false,
            lastEventBanner = banner,
            statusLog = log
        )
    }

    /**
     * Computes all legal tactical moves for the current player given the rolled dual dice.
     */
    fun legalMoves(state: SnakesLaddersState): List<ConquestMoveOption> {
        if (state.phase != SnakesPhase.CHOOSE_MOVE) return emptyList()
        val cur = state.currentPlayer
        val dashExtra = if (state.activeDashBoost) 2 else 0
        val dieValues = buildList {
            add(DieDraftOption.DIE_A to (state.dieA + dashExtra))
            if (state.dieB != state.dieA) {
                add(DieDraftOption.DIE_B to (state.dieB + dashExtra))
            }
            add(DieDraftOption.SUM to (state.dieA + state.dieB + dashExtra))
        }

        val enemyPositions = state.players
            .filter { it.id != cur.id }
            .flatMap { p -> p.heroes.filter { it.position in 1 until BOARD_SIZE && !it.isShielded } }
            .map { it.position }
            .toSet()

        val result = mutableListOf<ConquestMoveOption>()
        for (hero in cur.heroes) {
            if (hero.isCrowned) continue
            for ((opt, steps) in dieValues) {
                val rawTarget = hero.position + steps
                if (rawTarget > BOARD_SIZE) continue // Exact entry required for Crown Throne (64)
                val bridgeDest = WARP_BRIDGES[rawTarget]
                val trapDest = LAVA_TRAPS[rawTarget]
                val triggersBridge = bridgeDest != null
                val triggersTrap = trapDest != null && !hero.isShielded
                val baseAfterHazard = when {
                    bridgeDest != null -> bridgeDest
                    trapDest != null && !hero.isShielded -> trapDest
                    else -> rawTarget
                }
                // Fortress Guardian Gate (Tile 56): crossing/landing on 56 from below without Shield repels Hero -5 tiles!
                val breachesGateUnshielded = hero.position < GUARDIAN_GATE_TILE &&
                    baseAfterHazard >= GUARDIAN_GATE_TILE &&
                    !hero.isShielded &&
                    !triggersBridge
                val finalPos = if (breachesGateUnshielded) {
                    (GUARDIAN_GATE_TILE - GUARDIAN_REPEL_STEPS).coerceAtLeast(1)
                } else {
                    baseAfterHazard
                }
                val entersThrone = finalPos >= BOARD_SIZE
                val collectsRelic = !entersThrone && !breachesGateUnshielded &&
                    (rawTarget in RELIC_SHRINES || finalPos in RELIC_SHRINES)
                val capturesEnemy = !entersThrone && finalPos !in SAFE_SANCTUARIES && finalPos in enemyPositions
                val tag = when {
                    entersThrone -> MoveTacticTag.THRONE
                    capturesEnemy -> MoveTacticTag.CAPTURE
                    triggersBridge -> MoveTacticTag.BRIDGE
                    collectsRelic -> MoveTacticTag.RELIC
                    breachesGateUnshielded -> MoveTacticTag.GATE
                    triggersTrap -> MoveTacticTag.TRAP
                    finalPos in SAFE_SANCTUARIES -> MoveTacticTag.SAFE
                    else -> MoveTacticTag.ADVANCE
                }
                result.add(
                    ConquestMoveOption(
                        heroIndex = hero.tokenIndex,
                        dieOption = opt,
                        steps = steps,
                        fromPos = hero.position,
                        landingPos = rawTarget,
                        finalPos = finalPos,
                        tag = tag,
                        capturesEnemy = capturesEnemy,
                        triggersBridge = triggersBridge,
                        triggersTrap = triggersTrap,
                        triggersGate = breachesGateUnshielded,
                        collectsRelic = collectsRelic,
                        entersThrone = entersThrone
                    )
                )
            }
        }
        return result
    }

    /**
     * Executes the player's chosen tactical move (Hero + Die Draft option).
     */
    fun applyMove(state: SnakesLaddersState, move: ConquestMoveOption): SnakesLaddersState {
        if (state.phase != SnakesPhase.CHOOSE_MOVE) return state
        val cur = state.currentPlayer
        val hero = cur.heroes.getOrNull(move.heroIndex) ?: return state
        if (hero.isCrowned) return state

        val rawTarget = hero.position + move.steps
        if (rawTarget > BOARD_SIZE) return state

        val bridgeDest = WARP_BRIDGES[rawTarget]
        val trapDest = LAVA_TRAPS[rawTarget]
        var nextShield = hero.isShielded
        var trapBlocked = false
        var pointsEarned = 0
        var mineOwnerRewardId: Int? = null
        var eventBanner = ""
        val logParts = mutableListOf<String>()
        val updatedMines = state.plantedMines.toMutableMap()

        var finalPos = when {
            bridgeDest != null -> {
                pointsEarned += 20
                eventBanner = "🌉 WARP BRIDGE $rawTarget → $bridgeDest (+20 pts)"
                logParts += "crossed Warp Bridge $rawTarget→$bridgeDest (+20pts)"
                bridgeDest
            }
            trapDest != null -> {
                if (nextShield) {
                    nextShield = false
                    trapBlocked = true
                    pointsEarned += 15
                    eventBanner = "🛡️ SHIELD BLOCKED LAVA TRAP!"
                    logParts += "blocked Lava Trap at $rawTarget with Aegis Shield!"
                    rawTarget
                } else {
                    eventBanner = "🔥 LAVA TRAP! Knocked $rawTarget → $trapDest"
                    logParts += "hit Lava Trap $rawTarget→$trapDest"
                    trapDest
                }
            }
            else -> rawTarget
        }

        // Fortress Guardian Gate (Tile 56) breach check
        if (hero.position < GUARDIAN_GATE_TILE && finalPos >= GUARDIAN_GATE_TILE && bridgeDest == null) {
            if (nextShield) {
                nextShield = false
                pointsEarned += 25
                eventBanner = "🏰 AEGIS SHIELD BREACHED GUARDIAN GATE #56! (+25 PTS)"
                logParts += "shattered Guardian Gate #56 with Shield (+25pts)"
            } else {
                finalPos = (GUARDIAN_GATE_TILE - GUARDIAN_REPEL_STEPS).coerceAtLeast(1)
                pointsEarned -= 10
                eventBanner = "🏰 GUARDIAN GATE REPEL! Need Shield → Back to #$finalPos"
                logParts += "repelled by Iron Guardian at Gate #56 → #$finalPos (-10pts)"
            }
        }

        // Hidden Enemy Ambush Mine detonation check!
        val mineOwnerAtLanding = updatedMines[rawTarget]?.takeIf { it != cur.id }
            ?: updatedMines[finalPos]?.takeIf { it != cur.id }
        val mineTileHit = when {
            updatedMines[rawTarget] != null && updatedMines[rawTarget] != cur.id -> rawTarget
            updatedMines[finalPos] != null && updatedMines[finalPos] != cur.id -> finalPos
            else -> null
        }
        if (mineOwnerAtLanding != null && mineTileHit != null) {
            updatedMines.remove(mineTileHit)
            if (nextShield) {
                nextShield = false
                trapBlocked = true
                eventBanner = "🛡️ SHIELD DEFUSED ENEMY AMBUSH MINE ON #$mineTileHit!"
                logParts += "defused hidden Ambush Mine on #$mineTileHit with Shield"
            } else {
                finalPos = (finalPos - AMBUSH_MINE_KNOCKBACK).coerceAtLeast(1)
                pointsEarned -= 15
                mineOwnerRewardId = mineOwnerAtLanding
                eventBanner = "💥 AMBUSH MINE BLAST! -$AMBUSH_MINE_KNOCKBACK tiles & -15 PTS!"
                logParts += "stepped on hidden Ambush Mine (#$mineTileHit) → blasted to #$finalPos (-15pts)"
            }
        }

        // Relic Shrine bonus
        if (finalPos < BOARD_SIZE && (rawTarget in RELIC_SHRINES || finalPos in RELIC_SHRINES) && mineOwnerRewardId == null) {
            pointsEarned += 30
            nextShield = true
            eventBanner = "💎 RELIC CLAIMED! +30 PTS & SHIELD"
            logParts += "claimed Relic Shrine (+30pts + Shield)"
        }

        // Crown Throne arrival bonus
        val reachedThrone = finalPos >= BOARD_SIZE
        if (reachedThrone) {
            pointsEarned += 75
            nextShield = false
            eventBanner = "👑 HERO ${hero.romanLabel} CROWNED! (+75 PTS)"
            logParts += "crowned Hero ${hero.romanLabel} on Throne 64 (+75pts)"
        }

        // Check enemy captures at finalPos (unless Safe Sanctuary or Throne)
        var capturedCount = 0
        val capturedNames = mutableListOf<String>()
        val updatedPlayers = state.players.map { p ->
            if (p.id == cur.id) {
                p
            } else if (!reachedThrone && finalPos !in SAFE_SANCTUARIES && finalPos in 1 until BOARD_SIZE) {
                val newEnemyHeroes = p.heroes.map { eh ->
                    if (eh.position == finalPos) {
                        if (eh.isShielded) {
                            logParts += "cracked ${p.name}'s Shield at $finalPos"
                            eh.copy(isShielded = false)
                        } else {
                            capturedCount++
                            capturedNames += "${p.name}'s ${eh.romanLabel}"
                            val fallbackCheckpoint = CHECKPOINTS.lastOrNull { it < eh.position } ?: 0
                            eh.copy(position = fallbackCheckpoint)
                        }
                    } else eh
                }
                val ambushBonus = if (mineOwnerRewardId == p.id) 20 else 0
                p.copy(heroes = newEnemyHeroes, crownPoints = p.crownPoints + ambushBonus)
            } else if (mineOwnerRewardId == p.id) {
                p.copy(crownPoints = p.crownPoints + 20)
            } else p
        }.map { p ->
            if (p.id == cur.id) {
                val capturePoints = capturedCount * 35
                val stepProgressPts = if (finalPos > hero.position) (finalPos - hero.position) / 2 else 0
                val totalGain = pointsEarned + capturePoints + stepProgressPts
                val updatedHero = hero.copy(position = finalPos.coerceAtMost(BOARD_SIZE), isShielded = nextShield)
                p.copy(
                    heroes = p.heroes.map { if (it.tokenIndex == hero.tokenIndex) updatedHero else it },
                    crownPoints = (p.crownPoints + totalGain).coerceAtLeast(0),
                    capturesMade = p.capturesMade + capturedCount
                )
            } else p
        }

        if (capturedCount > 0) {
            eventBanner = "⚔️ CAPTURED ${capturedNames.joinToString()}! +${capturedCount * 35} PTS & BONUS TURN"
            logParts += "captured ${capturedNames.joinToString()} (+${capturedCount * 35}pts)"
        }

        val updatedCur = updatedPlayers[state.currentTurnIndex]
        val wonByThrone = updatedCur.crownedCount >= CROWN_HEROES_TO_WIN
        val wonByPoints = updatedCur.crownPoints >= CROWN_POINTS_TO_WIN

        if (wonByThrone || wonByPoints) {
            val reason = if (wonByThrone) {
                "Crowned $CROWN_HEROES_TO_WIN Heroes inside the Iron Citadel!"
            } else {
                "Reached ${updatedCur.crownPoints} Crown Points!"
            }
            return state.copy(
                players = updatedPlayers,
                plantedMines = updatedMines,
                phase = SnakesPhase.GAME_OVER,
                activeDashBoost = false,
                pendingShieldSelect = false,
                pendingSwapSelect = false,
                pendingMineSelect = false,
                winner = updatedCur,
                winReason = reason,
                lastMovedPlayerId = cur.id,
                lastMovedHeroIndex = hero.tokenIndex,
                lastFromPos = hero.position,
                lastToPos = finalPos,
                lastEventBanner = "🏆 ${updatedCur.name.uppercase()} CONQUERS THE IRON CITADEL!",
                statusLog = "🏆 ${updatedCur.name} wins! $reason",
                turnSequence = state.turnSequence + 1
            )
        }

        val isDoubles = state.dieA == state.dieB
        val bonusTurn = isDoubles || capturedCount > 0 || reachedThrone
        val nextTurnIndex = if (bonusTurn) state.currentTurnIndex else (state.currentTurnIndex + 1) % updatedPlayers.size

        val actionSummary = if (logParts.isNotEmpty()) {
            "${cur.name} Hero ${hero.romanLabel}: ${logParts.joinToString(", ")}."
        } else {
            "${cur.name} moved Hero ${hero.romanLabel} to Tile $finalPos (${move.dieOption.label}=${move.steps})."
        }
        val bonusSuffix = when {
            capturedCount > 0 -> " ⚔️ Capture Bonus Turn!"
            reachedThrone -> " 👑 Crown Bonus Turn!"
            isDoubles -> " 🎲 Doubles Bonus Turn!"
            else -> " ${updatedPlayers[nextTurnIndex].name}'s turn."
        }

        return state.copy(
            players = updatedPlayers,
            plantedMines = updatedMines,
            currentTurnIndex = nextTurnIndex,
            phase = SnakesPhase.WAIT_ROLL,
            activeDashBoost = false,
            pendingShieldSelect = false,
            pendingSwapSelect = false,
            pendingMineSelect = false,
            lastMovedPlayerId = cur.id,
            lastMovedHeroIndex = hero.tokenIndex,
            lastFromPos = hero.position,
            lastToPos = finalPos,
            lastEventBanner = eventBanner.ifBlank { if (trapBlocked) "🛡️ HAZARD DEFUSED!" else "" },
            statusLog = actionSummary + bonusSuffix,
            turnSequence = state.turnSequence + 1
        )
    }

    /**
     * Tactical Bot AI: evaluates tactical cards + all (Hero × Die Draft) choices based on [botAccuracy].
     */
    fun executeBotTurnAfterRoll(state: SnakesLaddersState): SnakesLaddersState {
        if (state.phase != SnakesPhase.CHOOSE_MOVE) return state
        var working = state
        val cur = working.currentPlayer
        val smart = Random.nextInt(100) < working.botAccuracy.coerceIn(10, 100)

        if (smart && working.mode == ConquestMode.TACTICAL) {
            // 1. Plant a hidden Ambush Mine 5..7 tiles ahead of the human's lead Hero!
            if (cur.mineCards > 0) {
                val enemyLeaderPos = working.players
                    .filter { it.id != cur.id }
                    .flatMap { it.heroes }
                    .filter { it.position in 12..56 }
                    .maxOfOrNull { it.position }
                if (enemyLeaderPos != null) {
                    val idealTiles = listOf(enemyLeaderPos + 6, enemyLeaderPos + 5, enemyLeaderPos + 7, enemyLeaderPos + 4)
                    val mineSpot = idealTiles.firstOrNull { canPlantMineAt(working, it) }
                    if (mineSpot != null) {
                        working = plantAmbushMine(working, mineSpot)
                    }
                }
            }

            // 2. Shield a Hero ready to breach Guardian Gate #56 OR threatened by enemy behind it
            if (working.currentPlayer.shieldCards > 0) {
                val curUpdated = working.currentPlayer
                val gateBreacher = curUpdated.heroes.firstOrNull { h ->
                    h.position in 45 until GUARDIAN_GATE_TILE && !h.isShielded &&
                        legalMoves(working).any { it.heroIndex == h.tokenIndex && it.landingPos >= GUARDIAN_GATE_TILE }
                }
                val threatenedHero = gateBreacher ?: curUpdated.heroes.firstOrNull { h ->
                    h.position in 18 until BOARD_SIZE && !h.isShielded && h.position !in SAFE_SANCTUARIES &&
                        working.players.any { e ->
                            e.id != curUpdated.id && e.heroes.any { eh -> eh.position in (h.position - 10) until h.position }
                        }
                }
                if (threatenedHero != null) {
                    working = applyShieldCard(working, threatenedHero.tokenIndex)
                }
            }

            // 3. Blink Swap to steal a huge lead (> 18 tiles) OR bypass Guardian Gate #56!
            if (working.currentPlayer.swapCards > 0) {
                val curUpdated = working.currentPlayer
                val myTrailing = curUpdated.heroes.filter { !it.isCrowned }.minByOrNull { it.position }
                val enemyLeader = working.players
                    .filter { it.id != curUpdated.id }
                    .flatMap { p -> p.heroes.map { p.id to it } }
                    .filter { (_, h) -> h.position in 35 until BOARD_SIZE && !h.isShielded }
                    .maxByOrNull { (_, h) -> h.position }
                if (myTrailing != null && enemyLeader != null &&
                    (enemyLeader.second.position >= GUARDIAN_GATE_TILE || (enemyLeader.second.position - myTrailing.position) >= 18)
                ) {
                    working = applySwapCard(working, myTrailing.tokenIndex, enemyLeader.first, enemyLeader.second.tokenIndex)
                }
            }

            // 4. Activate +2 Dash when it unlocks a Crown, Capture, Warp Bridge, or dodges a Trap/Gate!
            if (working.currentPlayer.dashCards > 0 && !working.activeDashBoost) {
                val normalBest = scoreMoves(working, legalMoves(working)).maxOfOrNull { it.second } ?: -999
                val withDash = working.copy(activeDashBoost = true)
                val dashBest = scoreMoves(withDash, legalMoves(withDash)).maxOfOrNull { it.second } ?: -999
                if (dashBest >= normalBest + 40) {
                    working = activateDashCard(working)
                }
            }
        }

        val options = legalMoves(working)
        if (options.isEmpty()) {
            val nextIdx = (working.currentTurnIndex + 1) % working.players.size
            return working.copy(
                currentTurnIndex = nextIdx,
                phase = SnakesPhase.WAIT_ROLL,
                activeDashBoost = false,
                turnSequence = working.turnSequence + 1
            )
        }

        val scored = scoreMoves(working, options).sortedByDescending { it.second }
        val chosen = if (smart) {
            scored.first().first
        } else {
            val pool = scored.take(minOf(3, scored.size))
            pool[Random.nextInt(pool.size)].first
        }
        return applyMove(working, chosen)
    }

    private fun scoreMoves(
        state: SnakesLaddersState,
        options: List<ConquestMoveOption>
    ): List<Pair<ConquestMoveOption, Int>> {
        val cur = state.currentPlayer
        return options.map { m ->
            var score = (m.finalPos - m.fromPos) * 2
            if (m.entersThrone) score += 260
            if (m.capturesEnemy) score += 145
            if (m.triggersBridge) score += 105
            if (m.collectsRelic) score += 85
            if (m.finalPos in SAFE_SANCTUARIES) score += 32
            if (m.triggersGate) score -= 140
            if (m.triggersTrap) score -= 125
            // Slight bonus for deploying a hero out of base camp early
            if (m.fromPos == 0 && m.finalPos > 0) score += 18
            // Avoid leaving hero unshielded within capture range of enemy
            if (m.finalPos !in SAFE_SANCTUARIES && !m.entersThrone) {
                val danger = state.players.filter { it.id != cur.id }.any { enemy ->
                    enemy.heroes.any { eh ->
                        val dist = m.finalPos - eh.position
                        dist in 1..10
                    }
                }
                if (danger) score -= 22
            }
            // Prefer pushing shielded/past-gate hero to finish the Throne
            if (m.finalPos >= GUARDIAN_GATE_TILE && !m.triggersGate && !m.triggersTrap) score += 40
            m to score
        }
    }

    /**
     * Converts tile 1..64 to (rowFromBottom 0..7, colFromLeft 0..7) in serpentine order.
     * Tile 1 = (0, 0) bottom-left; Tile 8 = (0, 7); Tile 9 = (1, 7); Tile 64 = (7, 0) top-left!
     */
    fun cellToRowCol(cell: Int): Pair<Int, Int> {
        val c = cell.coerceIn(1, BOARD_SIZE) - 1
        val row = c / GRID_DIM
        val colInRow = c % GRID_DIM
        val col = if (row % 2 == 0) colInRow else (GRID_DIM - 1 - colInRow)
        return row to col
    }

    /**
     * Inverse of [cellToRowCol]: converts visual (rowFromTop 0..7, colFromLeft 0..7) to tile 1..64.
     */
    fun visualRowColToCell(rowFromTop: Int, colFromLeft: Int): Int {
        val rFromBottom = (GRID_DIM - 1 - rowFromTop).coerceIn(0, GRID_DIM - 1)
        val c = colFromLeft.coerceIn(0, GRID_DIM - 1)
        val colInRow = if (rFromBottom % 2 == 0) c else (GRID_DIM - 1 - c)
        return rFromBottom * GRID_DIM + colInRow + 1
    }

    /**
     * Helper to calculate tile center distance for board animations.
     */
    fun tileDistance(fromTile: Int, toTile: Int): Int = abs(toTile - fromTile)
}
