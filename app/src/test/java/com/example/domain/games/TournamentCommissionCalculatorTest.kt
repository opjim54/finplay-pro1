package com.example.domain.games

import com.example.data.local.GameMatchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TournamentCommissionCalculatorTest {

    @Test
    fun vsBotWin_countsOnlyOneRealPlayerEntryFeeAndExcludesBotEntry() {
        val result = TournamentCommissionCalculator.calculateMatchCommission(
            gameId = "LUDO",
            entryFee = 100.0,
            outcome = GameMatchResult.WIN,
            isVsBot = true,
            prizePaid = 180.0,
            commissionPercent = 10.0
        )

        assertTrue(result.shouldRecord)
        assertEquals("VS_BOT_MATCH", result.sourceType)
        assertEquals(1, result.realPlayerCount)
        assertEquals(100.0, result.realGrossPool, 0.001)
        assertEquals(100.0, result.botEntryFeeExcluded, 0.001)
        // Strictly 10% of the 1 real player's ৳100 entry = ৳10 (NEVER ৳20 from fake bot entry!)
        assertEquals(10.0, result.commissionAmount, 0.001)
        assertTrue(result.referenceTitle.contains("Bot ৳0 Excluded"))
    }

    @Test
    fun vsBotLoss_countsOnlyOneRealPlayerEntryFee() {
        val result = TournamentCommissionCalculator.calculateMatchCommission(
            gameId = "BALL_POOL",
            entryFee = 200.0,
            outcome = GameMatchResult.LOSS,
            isVsBot = true,
            prizePaid = 0.0,
            commissionPercent = 10.0
        )

        assertTrue(result.shouldRecord)
        assertEquals("VS_BOT_MATCH", result.sourceType)
        assertEquals(1, result.realPlayerCount)
        assertEquals(200.0, result.realGrossPool, 0.001)
        assertEquals(20.0, result.commissionAmount, 0.001)
    }

    @Test
    fun pvpWin_countsBothRealPlayersEntryFees() {
        val result = TournamentCommissionCalculator.calculateMatchCommission(
            gameId = "SNAKES_LADDERS",
            entryFee = 100.0,
            outcome = GameMatchResult.WIN,
            isVsBot = false,
            prizePaid = 180.0,
            realPlayerCount = 2,
            commissionPercent = 10.0
        )

        assertTrue(result.shouldRecord)
        assertEquals("PVP_MATCH", result.sourceType)
        assertEquals(2, result.realPlayerCount)
        assertEquals(200.0, result.realGrossPool, 0.001)
        assertEquals(0.0, result.botEntryFeeExcluded, 0.001)
        // 2 real players × ৳100 = ৳200 real pool, ৳180 prize -> ৳20 commission
        assertEquals(20.0, result.commissionAmount, 0.001)
        assertTrue(result.referenceTitle.contains("CROWN CONQUEST"))
    }

    @Test
    fun pvpLoss_doesNotDoubleCountCommissionOnLoserClient() {
        val result = TournamentCommissionCalculator.calculateMatchCommission(
            gameId = "CHESS",
            entryFee = 100.0,
            outcome = GameMatchResult.LOSS,
            isVsBot = false,
            prizePaid = 0.0,
            realPlayerCount = 2
        )

        assertFalse(result.shouldRecord)
        assertEquals(0.0, result.commissionAmount, 0.001)
    }

    @Test
    fun drawRefund_recordsZeroCommissionInBothModes() {
        val botDraw = TournamentCommissionCalculator.calculateMatchCommission(
            gameId = "CARROM",
            entryFee = 100.0,
            outcome = GameMatchResult.DRAW,
            isVsBot = true,
            prizePaid = 0.0
        )
        val pvpDraw = TournamentCommissionCalculator.calculateMatchCommission(
            gameId = "CARROM",
            entryFee = 100.0,
            outcome = GameMatchResult.DRAW,
            isVsBot = false,
            prizePaid = 0.0
        )
        assertFalse(botDraw.shouldRecord)
        assertEquals(0.0, botDraw.commissionAmount, 0.001)
        assertFalse(pvpDraw.shouldRecord)
        assertEquals(0.0, pvpDraw.commissionAmount, 0.001)
    }
}
