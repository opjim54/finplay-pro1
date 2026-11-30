package com.example.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceProviderQuotaManagerTest {

    private fun seedProviders(
        usedA: Double = 0.0,
        usedB: Double = 0.0,
        periodKey: String = "2026-11",
        marginPct: Double = 2.0
    ): List<VoiceProviderConfig> = listOf(
        VoiceProviderConfig(
            providerId = "agora_account_a",
            accountName = "Agora Account A",
            appId = "956bf70ce6004065afd8e81842acc0e0",
            secretKeyName = "AGORA_CERT_ACCOUNT_A",
            status = VoiceProviderStatus.ACTIVE,
            priority = 1,
            monthlyThresholdMinutes = 9990.0,
            safetyMarginPercent = marginPct,
            monthlyParticipantMinutes = usedA,
            currentPeriodKey = periodKey
        ),
        VoiceProviderConfig(
            providerId = "agora_account_b",
            accountName = "Agora Account B",
            appId = "c838517175524109a443fa77d32ec39a",
            secretKeyName = "AGORA_CERT_ACCOUNT_B",
            status = VoiceProviderStatus.STANDBY,
            priority = 2,
            monthlyThresholdMinutes = 9990.0,
            safetyMarginPercent = marginPct,
            monthlyParticipantMinutes = usedB,
            currentPeriodKey = periodKey
        )
    )

    @Test
    fun `effective limit respects threshold 9990 and safety margin percent`() {
        val lim = VoiceProviderQuotaManager.effectiveLimitMinutes(9990.0, 2.0)
        // floor(9990 * 0.98) = floor(9790.2) = 9790
        assertEquals(9790.0, lim, 0.001)
    }

    @Test
    fun `new match rotates automatically from Account A to Account B once Account A reaches cutoff`() {
        val providers = seedProviders(usedA = 9790.0, usedB = 120.0, periodKey = "2026-11")
        val result = VoiceProviderQuotaManager.selectProviderForMatch(
            matchId = "match_new_101",
            existingAssignments = emptyMap(),
            providers = providers,
            targetPeriodKey = "2026-11"
        )
        assertTrue(result is VoiceSelectionResult.Assigned)
        val assigned = result as VoiceSelectionResult.Assigned
        assertEquals("agora_account_b", assigned.provider.providerId)
        assertFalse(assigned.reusedExistingMatchLock)
    }

    @Test
    fun `strict match session consistency keeps active match locked to Account A even after cutoff`() {
        val providers = seedProviders(usedA = 9950.0, usedB = 0.0, periodKey = "2026-11")
        val existingAssignments = mapOf(
            "match_active_55" to VoiceMatchAssignment(
                matchId = "match_active_55",
                providerId = "agora_account_a",
                appId = "956bf70ce6004065afd8e81842acc0e0",
                periodKey = "2026-11"
            )
        )

        // Player reconnecting or joining existing match_active_55 MUST stay on Account A
        val existingMatchRes = VoiceProviderQuotaManager.selectProviderForMatch(
            matchId = "match_active_55",
            existingAssignments = existingAssignments,
            providers = providers,
            targetPeriodKey = "2026-11"
        )
        assertTrue(existingMatchRes is VoiceSelectionResult.Assigned)
        val locked = existingMatchRes as VoiceSelectionResult.Assigned
        assertEquals("agora_account_a", locked.provider.providerId)
        assertTrue(locked.reusedExistingMatchLock)

        // Brand-new match_next_56 MUST rotate to Account B
        val newMatchRes = VoiceProviderQuotaManager.selectProviderForMatch(
            matchId = "match_next_56",
            existingAssignments = existingAssignments,
            providers = providers,
            targetPeriodKey = "2026-11"
        )
        assertTrue(newMatchRes is VoiceSelectionResult.Assigned)
        val rotated = newMatchRes as VoiceSelectionResult.Assigned
        assertEquals("agora_account_b", rotated.provider.providerId)
        assertFalse(rotated.reusedExistingMatchLock)
    }

    @Test
    fun `monthly period rollover resets usage counters and restores Account A`() {
        val providers = seedProviders(usedA = 9900.0, usedB = 9900.0, periodKey = "2026-11")
        val decResult = VoiceProviderQuotaManager.selectProviderForMatch(
            matchId = "match_dec_001",
            existingAssignments = emptyMap(),
            providers = providers,
            targetPeriodKey = "2026-12"
        )
        assertTrue(decResult is VoiceSelectionResult.Assigned)
        val assigned = decResult as VoiceSelectionResult.Assigned
        assertEquals("agora_account_a", assigned.provider.providerId)
        assertEquals(0.0, assigned.provider.monthlyParticipantMinutes, 0.001)
        assertEquals("2026-12", assigned.provider.currentPeriodKey)
    }

    @Test
    fun `gracefully disables voice chat for new matches when all accounts are exhausted`() {
        val providers = seedProviders(usedA = 9800.0, usedB = 9800.0, periodKey = "2026-11")
        val result = VoiceProviderQuotaManager.selectProviderForMatch(
            matchId = "match_full_999",
            existingAssignments = emptyMap(),
            providers = providers,
            targetPeriodKey = "2026-11"
        )
        assertTrue(result is VoiceSelectionResult.QuotaExhausted)
        val exhausted = result as VoiceSelectionResult.QuotaExhausted
        assertEquals("VOICE_QUOTA_EXHAUSTED", exhausted.reason)
        assertTrue(exhausted.userMessage.contains("Gameplay continues normally"))
    }

    @Test
    fun `alert levels escalate cleanly at 80, 90, 98, and 100 percent`() {
        assertEquals(VoiceAlertLevel.NORMAL, VoiceProviderQuotaManager.computeAlertLevel(5000.0, 10000.0))
        assertEquals(VoiceAlertLevel.WARNING_80, VoiceProviderQuotaManager.computeAlertLevel(8000.0, 10000.0))
        assertEquals(VoiceAlertLevel.HIGH_90, VoiceProviderQuotaManager.computeAlertLevel(9000.0, 10000.0))
        assertEquals(VoiceAlertLevel.CRITICAL_98, VoiceProviderQuotaManager.computeAlertLevel(9800.0, 10000.0))
        assertEquals(VoiceAlertLevel.EXHAUSTED, VoiceProviderQuotaManager.computeAlertLevel(10000.0, 10000.0))
    }

    @Test
    fun `app id and secret key validation rejects malformed values`() {
        assertTrue(VoiceProviderQuotaManager.isValidAppId("956bf70ce6004065afd8e81842acc0e0"))
        assertFalse(VoiceProviderQuotaManager.isValidAppId("short_id"))
        assertTrue(VoiceProviderQuotaManager.isValidSecretKeyName("AGORA_CERT_ACCOUNT_C"))
        assertFalse(VoiceProviderQuotaManager.isValidSecretKeyName("lowercase_key"))
    }
}
