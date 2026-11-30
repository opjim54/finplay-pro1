package com.example.domain.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnakesLaddersEngineTest {

    @Test
    fun newGame_initializesThreeHeroesPerPlayerAndTacticalCards() {
        val state = SnakesLaddersEngine.newGame(playerCount = 4, playVsBot = true)
        assertEquals(4, state.players.size)
        assertTrue(state.players.all { p -> p.heroes.size == 3 && p.heroes.all { it.position == 0 } })
        assertTrue(state.players.all { it.dashCards == 1 && it.shieldCards == 1 && it.swapCards == 1 })
        assertEquals(0, state.currentTurnIndex)
        assertEquals(SnakesPhase.WAIT_ROLL, state.phase)
    }

    @Test
    fun dualDiceRoll_generatesStrategicChoicesAcrossAllThreeHeroes() {
        val start = SnakesLaddersEngine.newGame(playerCount = 2, playVsBot = false)
        val rolled = SnakesLaddersEngine.rollDice(start, forcedDieA = 2, forcedDieB = 5)
        assertEquals(SnakesPhase.CHOOSE_MOVE, rolled.phase)

        val moves = SnakesLaddersEngine.legalMoves(rolled)
        // 3 Heroes × 3 die draft values (Die A=2, Die B=5, Sum=7) = 9 strategic choices
        assertEquals(9, moves.size)
        // Die B = 5 from pos 0 lands on Warp Bridge 5 -> 20!
        val bridgeMove = moves.firstOrNull { it.heroIndex == 0 && it.dieOption == DieDraftOption.DIE_B }
        assertNotNull(bridgeMove)
        assertTrue(bridgeMove!!.triggersBridge)
        assertEquals(20, bridgeMove.finalPos)
    }

    @Test
    fun captureEnemyHero_awardsPointsBonusTurnAndKnocksEnemyToCheckpoint() {
        val base = SnakesLaddersEngine.newGame(playerCount = 2, playVsBot = false)
        val p1 = base.players[0].copy(
            heroes = listOf(ConquestHero(0, 17), ConquestHero(1, 0), ConquestHero(2, 0))
        )
        val p2 = base.players[1].copy(
            heroes = listOf(ConquestHero(0, 22), ConquestHero(1, 0), ConquestHero(2, 0))
        )
        val rolled = SnakesLaddersEngine.rollDice(
            base.copy(players = listOf(p1, p2)),
            forcedDieA = 5,
            forcedDieB = 2
        )
        val captureMove = SnakesLaddersEngine.legalMoves(rolled)
            .first { it.heroIndex == 0 && it.dieOption == DieDraftOption.DIE_A }
        assertTrue(captureMove.capturesEnemy)

        val after = SnakesLaddersEngine.applyMove(rolled, captureMove)
        assertEquals(22, after.players[0].heroes[0].position)
        // Enemy knocked back to nearest checkpoint < 22 -> Tile 16
        assertEquals(16, after.players[1].heroes[0].position)
        assertEquals(1, after.players[0].capturesMade)
        assertTrue(after.players[0].crownPoints >= 35)
        // Bonus turn stays with Player 0!
        assertEquals(0, after.currentTurnIndex)
    }

    @Test
    fun shieldCard_blocksLavaTrapKnockback() {
        val base = SnakesLaddersEngine.newGame(playerCount = 2, playVsBot = false)
        val p1 = base.players[0].copy(
            heroes = listOf(ConquestHero(0, 15), ConquestHero(1, 0), ConquestHero(2, 0))
        )
        val shielded = SnakesLaddersEngine.applyShieldCard(base.copy(players = listOf(p1, base.players[1])), heroIndex = 0)
        assertTrue(shielded.players[0].heroes[0].isShielded)

        val rolled = SnakesLaddersEngine.rollDice(shielded, forcedDieA = 4, forcedDieB = 1)
        val moveOntoTrap = SnakesLaddersEngine.legalMoves(rolled)
            .first { it.heroIndex == 0 && it.dieOption == DieDraftOption.DIE_A } // 15 + 4 = 19 (Lava Trap 19->11)
        assertFalse(moveOntoTrap.triggersTrap)

        val after = SnakesLaddersEngine.applyMove(rolled, moveOntoTrap)
        assertEquals(19, after.players[0].heroes[0].position)
        assertFalse(after.players[0].heroes[0].isShielded) // Shield consumed cleanly
    }

    @Test
    fun crowningSecondHeroOnTile64_triggersImmediateVictory() {
        val base = SnakesLaddersEngine.newGame(playerCount = 2, playVsBot = false)
        val p1 = base.players[0].copy(
            heroes = listOf(ConquestHero(0, 64), ConquestHero(1, 60), ConquestHero(2, 10))
        )
        val rolled = SnakesLaddersEngine.rollDice(base.copy(players = listOf(p1, base.players[1])), forcedDieA = 4, forcedDieB = 2)
        val winMove = SnakesLaddersEngine.legalMoves(rolled)
            .first { it.heroIndex == 1 && it.dieOption == DieDraftOption.DIE_A }
        assertTrue(winMove.entersThrone)

        val after = SnakesLaddersEngine.applyMove(rolled, winMove)
        assertEquals(SnakesPhase.GAME_OVER, after.phase)
        assertEquals(0, after.winner?.id)
        assertEquals(2, after.players[0].crownedCount)
    }

    @Test
    fun cellToRowCol_serpentine8x8GridMath() {
        assertEquals(0 to 0, SnakesLaddersEngine.cellToRowCol(1))
        assertEquals(0 to 7, SnakesLaddersEngine.cellToRowCol(8))
        assertEquals(1 to 7, SnakesLaddersEngine.cellToRowCol(9))
        assertEquals(1 to 0, SnakesLaddersEngine.cellToRowCol(16))
        assertEquals(7 to 0, SnakesLaddersEngine.cellToRowCol(64))
        assertEquals(64, SnakesLaddersEngine.visualRowColToCell(0, 0))
        assertEquals(1, SnakesLaddersEngine.visualRowColToCell(7, 0))
    }

    @Test
    fun guardianGate56_repelsUnshieldedHeroAndBreachesWithShield() {
        val base = SnakesLaddersEngine.newGame(playerCount = 2, playVsBot = false)
        // Unshielded hero at 53 rolling 4 -> lands on 57, crossing Gate 56 -> repelled to 51!
        val unshieldedP1 = base.players[0].copy(
            heroes = listOf(ConquestHero(0, 53, isShielded = false), ConquestHero(1, 0), ConquestHero(2, 0))
        )
        val rolled1 = SnakesLaddersEngine.rollDice(base.copy(players = listOf(unshieldedP1, base.players[1])), forcedDieA = 4, forcedDieB = 2)
        val gateMove = SnakesLaddersEngine.legalMoves(rolled1).first { it.heroIndex == 0 && it.dieOption == DieDraftOption.DIE_A }
        assertTrue(gateMove.triggersGate)
        val afterRepel = SnakesLaddersEngine.applyMove(rolled1, gateMove)
        assertEquals(SnakesLaddersEngine.GUARDIAN_GATE_TILE - SnakesLaddersEngine.GUARDIAN_REPEL_STEPS, afterRepel.players[0].heroes[0].position)

        // Shielded hero at 53 rolling 4 -> breaches Gate 56 cleanly to 57 and consumes Shield!
        val shieldedP1 = base.players[0].copy(
            heroes = listOf(ConquestHero(0, 53, isShielded = true), ConquestHero(1, 0), ConquestHero(2, 0))
        )
        val rolled2 = SnakesLaddersEngine.rollDice(base.copy(players = listOf(shieldedP1, base.players[1])), forcedDieA = 4, forcedDieB = 2)
        val breachMove = SnakesLaddersEngine.legalMoves(rolled2).first { it.heroIndex == 0 && it.dieOption == DieDraftOption.DIE_A }
        assertFalse(breachMove.triggersGate)
        val afterBreach = SnakesLaddersEngine.applyMove(rolled2, breachMove)
        assertEquals(57, afterBreach.players[0].heroes[0].position)
        assertFalse(afterBreach.players[0].heroes[0].isShielded)
    }

    @Test
    fun ambushMine_blastsEnemyHeroBackAndRewardsMineOwner() {
        val base = SnakesLaddersEngine.newGame(playerCount = 2, playVsBot = false)
        // Player 0 plants a hidden mine on Tile 22
        val mined = SnakesLaddersEngine.plantAmbushMine(base, 22)
        assertEquals(1, mined.players[0].mineCards)
        assertEquals(0, mined.plantedMines[22])

        // Player 1's hero at 17 rolls 5 -> steps on Tile 22 -> blasted back 8 tiles to 14!
        val p2Ready = mined.players[1].copy(
            heroes = listOf(ConquestHero(0, 17), ConquestHero(1, 0), ConquestHero(2, 0)),
            crownPoints = 30
        )
        val p2Turn = mined.copy(
            players = listOf(mined.players[0], p2Ready),
            currentTurnIndex = 1
        )
        val rolled = SnakesLaddersEngine.rollDice(p2Turn, forcedDieA = 5, forcedDieB = 2)
        val stepOnMine = SnakesLaddersEngine.legalMoves(rolled).first { it.heroIndex == 0 && it.dieOption == DieDraftOption.DIE_A }
        val after = SnakesLaddersEngine.applyMove(rolled, stepOnMine)

        assertEquals(22 - SnakesLaddersEngine.AMBUSH_MINE_KNOCKBACK, after.players[1].heroes[0].position)
        assertFalse(22 in after.plantedMines)
        assertEquals(20, after.players[0].crownPoints)
    }
}
