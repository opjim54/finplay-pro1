package com.example.domain.voice

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

enum class VoiceProviderStatus {
    ACTIVE,
    STANDBY,
    DISABLED
}

enum class VoiceAlertLevel {
    NORMAL,
    WARNING_80,
    HIGH_90,
    CRITICAL_98,
    EXHAUSTED
}

/**
 * Multi-Account Agora Provider Configuration.
 * SECURITY: NEVER stores Agora App Certificates or RTC tokens — only the
 * Firebase Secret Manager key name (e.g. "AGORA_CERT_ACCOUNT_A").
 */
data class VoiceProviderConfig(
    val providerId: String,
    val accountName: String,
    val appId: String,
    val secretKeyName: String,
    val status: VoiceProviderStatus = VoiceProviderStatus.STANDBY,
    val priority: Int = 1,
    val monthlyThresholdMinutes: Double = 9990.0,
    val safetyMarginPercent: Double = 2.0,
    val monthlyParticipantMinutes: Double = 0.0,
    val currentPeriodKey: String = VoiceProviderQuotaManager.currentUtcPeriodKey(),
    val activeSessions: Int = 0,
    val lastReconciledMinutes: Double = 0.0,
    val reconciliationDeltaMinutes: Double = 0.0,
    val lastReconciledAtMillis: Long? = null,
    val lastReconciledBy: String = ""
) {
    val effectiveLimitMinutes: Double
        get() = VoiceProviderQuotaManager.effectiveLimitMinutes(monthlyThresholdMinutes, safetyMarginPercent)

    val remainingMinutes: Double
        get() = max(0.0, effectiveLimitMinutes - monthlyParticipantMinutes)

    val usageRatio: Float
        get() {
            val lim = effectiveLimitMinutes
            if (lim <= 0.0) return 1f
            return (monthlyParticipantMinutes / lim).toFloat().coerceIn(0f, 1f)
        }

    val alertLevel: VoiceAlertLevel
        get() = VoiceProviderQuotaManager.computeAlertLevel(monthlyParticipantMinutes, effectiveLimitMinutes)
}

data class VoiceMatchAssignment(
    val matchId: String,
    val providerId: String,
    val appId: String,
    val periodKey: String
)

data class VoiceMonthlyUsageRecord(
    val recordId: String,
    val providerId: String,
    val accountName: String,
    val periodKey: String,
    val participantMinutes: Double,
    val reconciledMinutes: Double,
    val thresholdMinutes: Double,
    val effectiveLimitMinutes: Double,
    val alertLevel: VoiceAlertLevel = VoiceAlertLevel.NORMAL
)

sealed class VoiceSelectionResult {
    data class Assigned(
        val provider: VoiceProviderConfig,
        val reusedExistingMatchLock: Boolean
    ) : VoiceSelectionResult()

    data class QuotaExhausted(
        val reason: String,
        val userMessage: String
    ) : VoiceSelectionResult()
}

object VoiceProviderQuotaManager {

    const val DEFAULT_THRESHOLD_MINUTES = 9990.0
    const val DEFAULT_SAFETY_MARGIN_PERCENT = 2.0

    private val APP_ID_REGEX = Regex("^[0-9a-fA-F]{32}$")
    private val SECRET_KEY_REGEX = Regex("^[A-Z0-9_]{3,64}$")

    fun currentUtcPeriodKey(nowMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(nowMillis))
    }

    fun isValidAppId(appId: String): Boolean = APP_ID_REGEX.matches(appId.trim())

    fun isValidSecretKeyName(secretKeyName: String): Boolean = SECRET_KEY_REGEX.matches(secretKeyName.trim())

    fun effectiveLimitMinutes(
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double
    ): Double {
        val safeThreshold = monthlyThresholdMinutes.coerceIn(0.0, 10_000_000.0)
        val safeMargin = safetyMarginPercent.coerceIn(0.0, 50.0)
        return floor(safeThreshold * (1.0 - safeMargin / 100.0))
    }

    fun computeAlertLevel(usedMinutes: Double, effectiveLimit: Double): VoiceAlertLevel {
        if (effectiveLimit <= 0.0) return VoiceAlertLevel.EXHAUSTED
        val ratio = usedMinutes / effectiveLimit
        return when {
            ratio >= 1.0 -> VoiceAlertLevel.EXHAUSTED
            ratio >= 0.98 -> VoiceAlertLevel.CRITICAL_98
            ratio >= 0.90 -> VoiceAlertLevel.HIGH_90
            ratio >= 0.80 -> VoiceAlertLevel.WARNING_80
            else -> VoiceAlertLevel.NORMAL
        }
    }

    /**
     * Resets monthly participant-minutes ONLY when the UTC monthly period (`YYYY-MM`) changes.
     */
    fun applyMonthlyRolloverIfNeeded(
        provider: VoiceProviderConfig,
        targetPeriodKey: String
    ): VoiceProviderConfig {
        if (provider.currentPeriodKey == targetPeriodKey) return provider
        return provider.copy(
            monthlyParticipantMinutes = 0.0,
            currentPeriodKey = targetPeriodKey
        )
    }

    /**
     * Evaluates provider eligibility for NEW matches only.
     */
    fun isEligibleForNewMatch(
        provider: VoiceProviderConfig,
        targetPeriodKey: String = currentUtcPeriodKey()
    ): Boolean {
        if (provider.status == VoiceProviderStatus.DISABLED) return false
        if (!isValidAppId(provider.appId)) return false
        if (!isValidSecretKeyName(provider.secretKeyName)) return false
        val normalized = applyMonthlyRolloverIfNeeded(provider, targetPeriodKey)
        return normalized.monthlyParticipantMinutes < normalized.effectiveLimitMinutes
    }

    /**
     * Selects the Agora provider for a match with STRICT MATCH SESSION CONSISTENCY:
     * 1. If `matchId` is already bound to a provider, ALWAYS reuse that locked provider
     *    (even if it recently crossed its monthly cutoff — never switch mid-match!).
     * 2. If `matchId` is new, rotate automatically to the highest-priority eligible provider
     *    with remaining quota.
     * 3. If no eligible provider remains, gracefully disable voice chat for new matches.
     */
    fun selectProviderForMatch(
        matchId: String,
        existingAssignments: Map<String, VoiceMatchAssignment>,
        providers: List<VoiceProviderConfig>,
        targetPeriodKey: String = currentUtcPeriodKey()
    ): VoiceSelectionResult {
        val rolledProviders = providers.map { applyMonthlyRolloverIfNeeded(it, targetPeriodKey) }

        val existing = existingAssignments[matchId]
        if (existing != null) {
            val locked = rolledProviders.firstOrNull { it.providerId == existing.providerId }
            return if (locked != null) {
                VoiceSelectionResult.Assigned(provider = locked, reusedExistingMatchLock = true)
            } else {
                VoiceSelectionResult.QuotaExhausted(
                    reason = "LOCKED_PROVIDER_MISSING",
                    userMessage = "Original voice provider for this match is unavailable."
                )
            }
        }

        val next = selectCurrentProviderForNewMatches(rolledProviders, targetPeriodKey)
        return if (next != null) {
            VoiceSelectionResult.Assigned(provider = next, reusedExistingMatchLock = false)
        } else {
            VoiceSelectionResult.QuotaExhausted(
                reason = "VOICE_QUOTA_EXHAUSTED",
                userMessage = "Voice chat is temporarily paused for new matches because all configured Agora accounts reached their monthly quota. Gameplay continues normally."
            )
        }
    }

    fun selectCurrentProviderForNewMatches(
        providers: List<VoiceProviderConfig>,
        targetPeriodKey: String = currentUtcPeriodKey()
    ): VoiceProviderConfig? {
        return providers
            .map { applyMonthlyRolloverIfNeeded(it, targetPeriodKey) }
            .filter { isEligibleForNewMatch(it, targetPeriodKey) }
            .sortedWith(
                compareBy<VoiceProviderConfig>(
                    { if (it.status == VoiceProviderStatus.ACTIVE) 0 else 1 },
                    { it.priority },
                    { it.providerId }
                )
            )
            .firstOrNull()
    }

    fun defaultSeedProviders(periodKey: String = currentUtcPeriodKey()): List<VoiceProviderConfig> = listOf(
        VoiceProviderConfig(
            providerId = "agora_account_a",
            accountName = "Agora Primary (Account A)",
            appId = "956bf70ce6004065afd8e81842acc0e0",
            secretKeyName = "AGORA_CERT_ACCOUNT_A",
            status = VoiceProviderStatus.ACTIVE,
            priority = 1,
            monthlyThresholdMinutes = DEFAULT_THRESHOLD_MINUTES,
            safetyMarginPercent = DEFAULT_SAFETY_MARGIN_PERCENT,
            monthlyParticipantMinutes = 0.0,
            currentPeriodKey = periodKey
        ),
        VoiceProviderConfig(
            providerId = "agora_account_b",
            accountName = "Agora Secondary (Account B)",
            appId = "c838517175524109a443fa77d32ec39a",
            secretKeyName = "AGORA_CERT_ACCOUNT_B",
            status = VoiceProviderStatus.STANDBY,
            priority = 2,
            monthlyThresholdMinutes = DEFAULT_THRESHOLD_MINUTES,
            safetyMarginPercent = DEFAULT_SAFETY_MARGIN_PERCENT,
            monthlyParticipantMinutes = 0.0,
            currentPeriodKey = periodKey
        )
    )

    fun formatMinutes(minutes: Double): String {
        val rounded = (minutes * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) {
            String.format(Locale.US, "%,d min", rounded.toLong())
        } else {
            String.format(Locale.US, "%,.1f min", rounded)
        }
    }
}
