package com.example.payment.piprapay

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties

object PipraPayDefaults {
    const val DEFAULT_BASE_URL = "https://payment.jtblion.top"
    const val DEFAULT_API_BASE_URL = "https://payment.jtblion.top/api"
    const val PATH_CREATE_CHARGE = "/api/create-charge"
    const val PATH_CHECKOUT_REDIRECT = "/api/checkout/redirect"
    const val PATH_VERIFY_PAYMENT = "/api/verify-payment"
    const val PATH_VERIFY_PAYMENT_LEGACY = "/api/verify-payments"
    const val PATH_REFUND_PAYMENT = "/api/refund-payment"
    const val DEFAULT_CURRENCY = "BDT"
    const val REDIRECT_SUCCESS_URL = "https://finplay.app.local/piprapay/success"
    const val REDIRECT_CANCEL_URL = "https://finplay.app.local/piprapay/cancel"
    const val API_KEY_PLACEHOLDER = "PIPRAPAY_API_KEY_DEFAULT_VALUE"
}

enum class PipraPayConfigSource {
    CLOUD_LIVE,
    LOCAL_CACHE_FALLBACK,
    DEFAULT_FALLBACK
}

@Keep
@IgnoreExtraProperties
data class PipraPayGlobalConfig(
    val autoDepositEnabled: Boolean = true,
    val baseUrl: String = PipraPayDefaults.DEFAULT_BASE_URL,
    val currency: String = PipraPayDefaults.DEFAULT_CURRENCY,
    val updatedByEmail: String = "",
    val updatedByUid: String = "",
    val updatedAtMillis: Long = 0L,
    val source: PipraPayConfigSource = PipraPayConfigSource.DEFAULT_FALLBACK
)

data class PipraPayChargeResult(
    val ppId: String,
    val checkoutUrl: String,
    val orderId: String,
    val requestedAmount: Double
)

data class PipraPayVerificationResult(
    val ppId: String,
    val status: String,
    val isCompleted: Boolean,
    val verifiedAmount: Double,
    val paymentMethod: String,
    val senderNumber: String,
    val transactionId: String,
    val paidAt: String,
    val rawMessage: String = ""
)

data class PipraPayRefundResult(
    val ppId: String,
    val refunded: Boolean,
    val status: String,
    val message: String
)

data class PendingPipraPaySession(
    val ppId: String,
    val orderId: String,
    val checkoutUrl: String,
    val requestedAmount: Double,
    val localUserId: Long,
    val baseUrl: String,
    val createdAtMillis: Long,
    val selectedMethod: String = ""
)

enum class PipraPayUiPhase {
    IDLE,
    CREATING_CHARGE,
    CHECKOUT_OPEN,
    VERIFYING,
    CREDITED,
    CANCELLED,
    FAILED
}

data class PipraPayDepositUiState(
    val phase: PipraPayUiPhase = PipraPayUiPhase.IDLE,
    val activeSession: PendingPipraPaySession? = null,
    val pendingSession: PendingPipraPaySession? = null,
    val creditedAmount: Double = 0.0,
    val creditedMethod: String = "",
    val creditedPpId: String = "",
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val isApiKeyConfigured: Boolean = false
)

data class PipraPayConnectionTestResult(
    val success: Boolean,
    val httpCode: Int = 0,
    val summary: String
)
