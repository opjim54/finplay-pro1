package com.example.domain.games

import com.example.data.local.GameMatchResult
import kotlin.math.roundToLong

/**
 * Result of real-player-only tournament admin commission accounting.
 * Guarantees bot entry fees are NEVER counted toward gross pool or admin commission.
 */
data class TournamentCommissionBreakdown(
    val shouldRecord: Boolean,
    val sourceType: String,           // "PVP_MATCH", "VS_BOT_MATCH", or "NONE"
    val realPlayerCount: Int,         // 1 for Vs Bot, 2+ for real PvP
    val realGrossPool: Double,        // Strictly sum of REAL human players' entry fees
    val botEntryFeeExcluded: Double,  // Bot virtual entry excluded (always ৳0 real inflow)
    val prizePaid: Double,
    val commissionPercent: Double,
    val commissionAmount: Double,     // Strictly calculated from realGrossPool only
    val referenceTitle: String
)

/**
 * Pure, deterministic Admin Commission Calculator for FynPlay Pro Tournaments.
 *
 * Core Accounting Rules:
 * 1. Real Players Only: In a Vs-Bot match, only 1 real human player paid an entry fee.
 *    Bot entry fee is strictly ৳0 and is NEVER added to gross pool or commission.
 * 2. No Commission on Free Matches or Refunded Draws: Draws refund 100% entry fee -> ৳0 commission.
 * 3. PvP Anti-Double-Count: In 1v1 real PvP, commission is recorded once on the WIN settlement
 *    using the true real-player pool (`entryFee * realPlayerCount`).
 * 4. Vs-Bot Single-Player Accounting: Commission is calculated strictly as
 *    `realPlayerEntryFee * (commissionPercent / 100.0)` on non-draw settled matches.
 */
object TournamentCommissionCalculator {
    const val DEFAULT_COMMISSION_PERCENT = 10.0

    fun displayGameName(gameId: String): String = when (gameId.trim().uppercase()) {
        "SNAKES_LADDERS" -> "CROWN CONQUEST"
        "BALL_POOL" -> "8-BALL POOL"
        "SHOLO_GUTI" -> "SHOLO GUTI"
        "CONNECT_FOUR" -> "CROWN CONNECT FOUR"
        "FRUIT_SLASH" -> "FRUIT SLASH"
        "WAR_LAND" -> "WAR LAND"
        "STRIKE_ARENA" -> "STRIKE ARENA"
        "CAR_RACING" -> "APEX FURY 3D RACING"
        "BADMINTON", "BADMINTON_DOUBLES" -> "FINPLAY BADMINTON PRO"
        "FREE_FIRE" -> "FREE FIRE"
        else -> gameId.trim().uppercase().replace("_", " ").ifBlank { "ARENA" }
    }

    fun calculateMatchCommission(
        gameId: String,
        entryFee: Double,
        outcome: GameMatchResult,
        isVsBot: Boolean,
        prizePaid: Double,
        realPlayerCount: Int = if (isVsBot) 1 else 2,
        commissionPercent: Double = DEFAULT_COMMISSION_PERCENT
    ): TournamentCommissionBreakdown {
        val safeFee = entryFee.coerceAtLeast(0.0)
        val safePct = commissionPercent.coerceIn(0.0, 50.0)
        val safePrize = prizePaid.coerceAtLeast(0.0)
        val displayGame = displayGameName(gameId)

        // Rule 2: Zero commission on free matches or 100%-refunded draws
        if (safeFee <= 0.0 || outcome == GameMatchResult.DRAW) {
            return TournamentCommissionBreakdown(
                shouldRecord = false,
                sourceType = "NONE",
                realPlayerCount = if (isVsBot) 1 else realPlayerCount.coerceAtLeast(2),
                realGrossPool = 0.0,
                botEntryFeeExcluded = 0.0,
                prizePaid = 0.0,
                commissionPercent = safePct,
                commissionAmount = 0.0,
                referenceTitle = ""
            )
        }

        return if (isVsBot) {
            // Rule 1 & 4: Strictly 1 real player's entry fee ONLY. Bot entry fee is ৳0!
            val realPool = round2(safeFee)
            val commission = round2((realPool * (safePct / 100.0)).coerceIn(0.0, realPool))
            val outcomeTag = if (outcome == GameMatchResult.WIN) "Win" else "Loss"
            TournamentCommissionBreakdown(
                shouldRecord = commission > 0.0,
                sourceType = "VS_BOT_MATCH",
                realPlayerCount = 1,
                realGrossPool = realPool,
                botEntryFeeExcluded = realPool,
                prizePaid = if (outcome == GameMatchResult.WIN) safePrize else 0.0,
                commissionPercent = safePct,
                commissionAmount = commission,
                referenceTitle = "$displayGame • Vs Bot ($outcomeTag) • 1 Real Player Only (Real Entry ৳${realPool.toInt()} | Bot ৳0 Excluded | ${safePct.toInt()}%)"
            )
        } else {
            // Rule 3: Real PvP match — both/all real players paid real entry fees.
            // Record commission strictly on WIN settlement to avoid double-counting on loser's client.
            val players = realPlayerCount.coerceAtLeast(2)
            if (outcome != GameMatchResult.WIN) {
                return TournamentCommissionBreakdown(
                    shouldRecord = false,
                    sourceType = "PVP_MATCH",
                    realPlayerCount = players,
                    realGrossPool = 0.0,
                    botEntryFeeExcluded = 0.0,
                    prizePaid = 0.0,
                    commissionPercent = safePct,
                    commissionAmount = 0.0,
                    referenceTitle = ""
                )
            }
            val realPool = round2(safeFee * players)
            val rawCommission = if (safePrize > 0.0 && safePrize < realPool) {
                (realPool - safePrize).coerceIn(0.0, realPool)
            } else {
                (realPool * (safePct / 100.0)).coerceIn(0.0, realPool)
            }
            val commission = round2(rawCommission)
            TournamentCommissionBreakdown(
                shouldRecord = commission > 0.0,
                sourceType = "PVP_MATCH",
                realPlayerCount = players,
                realGrossPool = realPool,
                botEntryFeeExcluded = 0.0,
                prizePaid = safePrize,
                commissionPercent = safePct,
                commissionAmount = commission,
                referenceTitle = "$displayGame • PvP ($players Real Players | Real Pool ৳${realPool.toInt()} | Prize ৳${safePrize.toInt()})"
            )
        }
    }

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
}
