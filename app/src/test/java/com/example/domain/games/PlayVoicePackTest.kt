package com.example.domain.games

import com.example.data.local.PlayWalletEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PlayVoicePackTest {

    private fun baseWallet(
        coins: Double = 1000.0,
        skillChargesJson: String = "{}"
    ): PlayWalletEntity = PlayWalletEntity(
        ownerUserId = 1L,
        tournamentBalance = 0.0,
        winningBalance = 0.0,
        gameBalance = coins,
        skillChargesJson = skillChargesJson,
        updatedAt = 1_000L
    )

    @Test
    fun purchaseCharacterVoicePackDeductsCoinsAddsDurationAndAutoEquips() {
        val eva = requireNotNull(PlayArmoryCatalog.itemById(PlayArmoryCatalog.VOICE_PACK_15M))
        val wallet = baseWallet(coins = 200.0)

        val afterBuy = PlayArmoryCatalog.applyVoicePackPurchase(wallet, eva, nowMillis = 2_000L)

        assertEquals(150.0, afterBuy.gameBalance, 0.001)
        assertEquals(eva.id, PlayArmoryCatalog.equippedVoicePackId(afterBuy))
        assertEquals("Eva", PlayArmoryCatalog.equippedVoicePack(afterBuy)?.voiceShortLabel)
        assertEquals(15 * 60, PlayArmoryCatalog.voiceSecondsRemaining(afterBuy))
        assertEquals(15 * 60, PlayArmoryCatalog.voicePackSeconds(afterBuy, eva.id))
    }

    @Test
    fun switchingEquippedVoicePackReflectsEachPacksIndependentDuration() {
        val eva = requireNotNull(PlayArmoryCatalog.itemById(PlayArmoryCatalog.VOICE_PACK_15M))
        val sophia = requireNotNull(PlayArmoryCatalog.itemById(PlayArmoryCatalog.VOICE_PACK_45M))
        var wallet = baseWallet(coins = 500.0)

        wallet = PlayArmoryCatalog.applyVoicePackPurchase(wallet, eva, nowMillis = 2_000L)
        wallet = PlayArmoryCatalog.applyVoicePackPurchase(wallet, sophia, nowMillis = 3_000L)

        // Sophia was purchased last so she is auto-equipped
        assertEquals(sophia.id, PlayArmoryCatalog.equippedVoicePackId(wallet))
        assertEquals(45 * 60, PlayArmoryCatalog.voiceSecondsRemaining(wallet))
        assertEquals(60 * 60, PlayArmoryCatalog.totalVoiceSecondsRemaining(wallet))

        // Consume 120s from Sophia only; Eva stays untouched at 900s
        val (afterTalk, sophiaLeft) = PlayArmoryCatalog.applyConsumeEquippedVoiceSeconds(wallet, 120, nowMillis = 4_000L)
        assertEquals(45 * 60 - 120, sophiaLeft)
        assertEquals(45 * 60 - 120, PlayArmoryCatalog.voiceSecondsRemaining(afterTalk))
        assertEquals(15 * 60, PlayArmoryCatalog.voicePackSeconds(afterTalk, eva.id))

        // Equip Eva -> HUD timer immediately switches to Eva's 15:00 duration
        val equippedEva = PlayArmoryCatalog.applyVoicePackEquip(afterTalk, eva, nowMillis = 5_000L)
        assertEquals(eva.id, PlayArmoryCatalog.equippedVoicePackId(equippedEva))
        assertEquals(15 * 60, PlayArmoryCatalog.voiceSecondsRemaining(equippedEva))
        assertEquals(45 * 60 - 120, PlayArmoryCatalog.voicePackSeconds(equippedEva, sophia.id))
    }

    @Test
    fun legacyVoiceBalanceMigratesCleanlyToEvaPack() {
        val legacyWallet = baseWallet(
            coins = 100.0,
            skillChargesJson = """{"voice_pack_seconds":420}"""
        )

        assertEquals(PlayArmoryCatalog.VOICE_PACK_15M, PlayArmoryCatalog.equippedVoicePackId(legacyWallet))
        assertEquals(420, PlayArmoryCatalog.voiceSecondsRemaining(legacyWallet))
        assertEquals(420, PlayArmoryCatalog.voicePackSeconds(legacyWallet, PlayArmoryCatalog.VOICE_PACK_15M))

        val (afterConsume, remaining) = PlayArmoryCatalog.applyConsumeEquippedVoiceSeconds(legacyWallet, 20, nowMillis = 6_000L)
        assertEquals(400, remaining)
        assertEquals(400, PlayArmoryCatalog.voiceSecondsRemaining(afterConsume))
    }

    @Test
    fun cannotEquipVoicePackWithZeroRemainingDuration() {
        val zane = requireNotNull(PlayArmoryCatalog.itemById(PlayArmoryCatalog.VOICE_PACK_120M))
        val emptyWallet = baseWallet(coins = 500.0)

        assertNull(PlayArmoryCatalog.equippedVoicePack(emptyWallet))
        assertThrows(IllegalArgumentException::class.java) {
            PlayArmoryCatalog.applyVoicePackEquip(emptyWallet, zane, nowMillis = 2_000L)
        }
    }

    @Test
    fun formatVoiceTimeRendersMinutesSecondsAndHoursAccurately() {
        assertEquals("00:00", PlayArmoryCatalog.formatVoiceTime(0))
        assertEquals("09:05", PlayArmoryCatalog.formatVoiceTime(545))
        assertEquals("15:00", PlayArmoryCatalog.formatVoiceTime(900))
        assertEquals("2:00:00", PlayArmoryCatalog.formatVoiceTime(7200))
        assertNotNull(PlayArmoryCatalog.itemById(PlayArmoryCatalog.VOICE_PACK_300M)?.voiceShortLabel)
    }
}
