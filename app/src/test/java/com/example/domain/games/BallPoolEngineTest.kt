package com.example.domain.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class BallPoolEngineTest {

    private fun settleShot(initial: BallPoolState, maxTicks: Int = 800): BallPoolState {
        var cur = initial
        var ticks = 0
        while (cur.phase == PoolPhase.MOVING && ticks < maxTicks) {
            cur = BallPoolEngine.updatePhysics(cur, dt = 0.016f)
            ticks++
        }
        return cur
    }

    @Test
    fun maxPowerBreakShot_scattersRackCleanlyWithoutTunnelingOrEscapingTable() {
        val start = BallPoolEngine.newGame(isVsBot = true)
        val shot = BallPoolEngine.shootByAngleAndPower(start, (-PI / 2.0).toFloat(), 1.0f)
        assertEquals(PoolPhase.MOVING, shot.phase)

        val settled = settleShot(shot)
        assertTrue(
            "Physics must settle cleanly and never stall in MOVING",
            settled.phase != PoolPhase.MOVING
        )
        // Every non-pocketed ball must stay strictly within table cushions
        val active = settled.balls.filter { !it.isPocketed }
        assertTrue(active.all {
            abs(it.x) <= BallPoolEngine.TABLE_HALF_W && abs(it.y) <= BallPoolEngine.TABLE_HALF_H
        })
        // Rack balls must actually have scattered (no tunneling straight through the apex ball!)
        val movedObjectBalls = settled.balls.count { b ->
            !b.isCue && (b.isPocketed || b.y != start.balls.first { it.number == b.number }.y)
        }
        assertTrue("Break shot must collide with and scatter the rack (moved=$movedObjectBalls)", movedObjectBalls >= 4)
    }

    @Test
    fun raycastAimGuide_detectsFirstObjectBallAndGhostContactPoint() {
        val state = BallPoolEngine.newGame(isVsBot = true)
        // Aim straight up (-PI/2) at the apex ball (#1)
        val guide = BallPoolEngine.computeAimGuide(state, (-PI / 2.0).toFloat())
        assertNotNull(guide)
        assertEquals(1, guide!!.hitBallNumber)
        assertTrue(guide.isLegalTarget)
        assertNotNull(guide.targetLineEndX)
        assertNotNull(guide.targetLineEndY)
    }

    @Test
    fun directPocketShot_sinksTargetBallAndKeepsTurn() {
        // Place Cue Ball directly behind Ball #1 aimed straight into Top-Left corner pocket
        val cue = PoolBall(number = 0, x = -0.30f, y = -0.98f)
        val ball1 = PoolBall(number = 1, x = -0.60f, y = -1.28f)
        val eight = PoolBall(number = 8, x = 0.50f, y = 0.50f)
        val state = BallPoolState(
            balls = listOf(cue, ball1, eight),
            turn = PoolTurn.PLAYER_1,
            phase = PoolPhase.AIMING,
            isBreakShot = false
        )
        val angle = kotlin.math.atan2(ball1.y - cue.y, ball1.x - cue.x)
        val shot = BallPoolEngine.shootByAngleAndPower(state, angle, 0.55f)
        val settled = settleShot(shot)

        assertTrue("Target ball #1 must be pocketed", settled.balls.first { it.number == 1 }.isPocketed)
        assertEquals(PoolTurn.PLAYER_1, settled.turn)
        assertEquals(PoolBallGroup.SOLIDS, settled.player1Group)
        assertEquals(PoolPhase.AIMING, settled.phase)
    }

    @Test
    fun scratchFoul_grantsOpponentBallInHandAndBotPlacesCueCleanly() {
        // Shoot cue ball straight into Top-Right corner pocket
        val cue = PoolBall(number = 0, x = 0.55f, y = -1.25f)
        val ball2 = PoolBall(number = 2, x = -0.40f, y = 0.40f)
        val eight = PoolBall(number = 8, x = 0.0f, y = 0.0f)
        val state = BallPoolState(
            balls = listOf(cue, ball2, eight),
            turn = PoolTurn.PLAYER_1,
            phase = PoolPhase.AIMING,
            isVsBot = true,
            isBreakShot = false
        )
        val pocket = BallPoolEngine.POCKETS[1] // Top-Right
        val angle = kotlin.math.atan2(pocket.y - cue.y, pocket.x - cue.x)
        val settled = settleShot(BallPoolEngine.shootByAngleAndPower(state, angle, 0.50f))

        assertEquals(PoolPhase.BALL_IN_HAND, settled.phase)
        assertEquals(PoolTurn.PLAYER_2, settled.turn)
        assertTrue(settled.lastShotWasFoul)

        // Bot picks a valid Ball-in-Hand spot and transitions cleanly back to AIMING
        val (bx, by) = BallPoolBotAi.chooseBallInHandSpot(settled)
        val placed = BallPoolEngine.placeCueBall(settled, bx, by)
        assertEquals(PoolPhase.AIMING, placed.phase)
        assertFalse(placed.balls.first { it.isCue }.isPocketed)
    }
}
