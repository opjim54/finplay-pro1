package com.example.payment.piprapay

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.games.PlayWalletRepository
import com.example.data.local.AppDatabase
import com.example.data.local.PlayWalletLedgerEntity
import com.example.data.local.PlayWalletRequestEntity
import com.example.data.local.UserEntity
import com.example.data.local.WalletLedgerKind
import com.example.data.local.WalletPaymentChannel
import com.example.data.local.WalletRequestStatus
import com.example.data.local.WalletRequestType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PipraPaySystemTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var walletRepo: PlayWalletRepository
    private lateinit var configRepo: PipraPayConfigRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        walletRepo = PlayWalletRepository(db)
        configRepo = PipraPayConfigRepository(context)
        configRepo.clearPendingSession()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun baseUrlNormalization_stripsAdminAndApiSuffixesAndRejectsInsecureUrls() {
        val fromAdmin = PipraPayApiClient.normalizeAndValidateBaseUrl("https://payment.jtblion.top/admin")
        assertTrue(fromAdmin.isSuccess)
        assertEquals("https://payment.jtblion.top", fromAdmin.getOrThrow())

        val fromTrailingSlash = PipraPayApiClient.normalizeAndValidateBaseUrl("https://payment.jtblion.top/admin/")
        assertTrue(fromTrailingSlash.isSuccess)
        assertEquals("https://payment.jtblion.top", fromTrailingSlash.getOrThrow())

        val fromApi = PipraPayApiClient.normalizeAndValidateBaseUrl("https://payment.jtblion.top/api/")
        assertTrue(fromApi.isSuccess)
        assertEquals("https://payment.jtblion.top", fromApi.getOrThrow())

        // Insecure HTTP and localhost must be rejected
        assertTrue(PipraPayApiClient.normalizeAndValidateBaseUrl("http://payment.jtblion.top").isFailure)
        assertTrue(PipraPayApiClient.normalizeAndValidateBaseUrl("https://localhost/admin").isFailure)
        assertTrue(PipraPayApiClient.normalizeAndValidateBaseUrl("not-a-url").isFailure)
    }

    @Test
    fun apiKeyCheck_rejectsPlaceholderAndBlankAcceptsRealKey() {
        assertFalse(PipraPayApiClient { "" }.isApiKeyConfigured())
        assertFalse(PipraPayApiClient { PipraPayDefaults.API_KEY_PLACEHOLDER }.isApiKeyConfigured())
        assertTrue(PipraPayApiClient { "pp_live_9876543210abcdef" }.isApiKeyConfigured())
    }

    @Test
    fun parseCreateChargeResponse_handlesFlatAndNestedDataAndRejectsErrors() {
        val flatJson = """
            {
              "status": true,
              "pp_id": "PP88442211",
              "pp_url": "https://payment.jtblion.top/pay/PP88442211"
            }
        """.trimIndent()
        val flatRes = PipraPayApiClient.parseCreateChargeResponse(flatJson, "FP-1-100", 250.0).getOrThrow()
        assertEquals("PP88442211", flatRes.ppId)
        assertEquals("https://payment.jtblion.top/pay/PP88442211", flatRes.checkoutUrl)
        assertEquals(250.0, flatRes.requestedAmount, 0.001)

        val nestedJson = """
            {
              "status": "success",
              "data": {
                "payment_url": "https://payment.jtblion.top/checkout?pp_id=INV990011"
              }
            }
        """.trimIndent()
        val nestedRes = PipraPayApiClient.parseCreateChargeResponse(nestedJson, "FP-1-101", 500.0).getOrThrow()
        assertEquals("INV990011", nestedRes.ppId)
        assertEquals("https://payment.jtblion.top/checkout?pp_id=INV990011", nestedRes.checkoutUrl)

        val failedJson = """{"status": false, "message": "Invalid API Key"}"""
        assertTrue(PipraPayApiClient.parseCreateChargeResponse(failedJson, "FP-1-102", 100.0).isFailure)

        val insecureUrlJson = """{"status": true, "pp_id": "PP123", "pp_url": "http://payment.jtblion.top/pay/PP123"}"""
        assertTrue(PipraPayApiClient.parseCreateChargeResponse(insecureUrlJson, "FP-1-103", 100.0).isFailure)
    }

    @Test
    fun parseVerifyPaymentResponse_distinguishesCompletedPendingAndCancelled() {
        val completedJson = """
            {
              "pp_id": "PP88442211",
              "status": "completed",
              "amount": "1,250.00",
              "payment_method": "bKash Personal",
              "sender_number": "01711223344",
              "transaction_id": "BKX774422",
              "date": "2026-11-26 22:00:00"
            }
        """.trimIndent()
        val completed = PipraPayApiClient.parseVerifyPaymentResponse(completedJson, "PP88442211").getOrThrow()
        assertTrue(completed.isCompleted)
        assertEquals(1250.0, completed.verifiedAmount, 0.001)
        assertEquals("bKash Personal", completed.paymentMethod)
        assertEquals("BKX774422", completed.transactionId)

        val pendingJson = """{"pp_id": "PP88442212", "status": "pending", "amount": "100"}"""
        val pending = PipraPayApiClient.parseVerifyPaymentResponse(pendingJson, "PP88442212").getOrThrow()
        assertFalse(pending.isCompleted)
        assertEquals("pending", pending.status)

        val cancelledJson = """{"data": {"pp_id": "PP88442213", "status": "cancelled", "amount": "100"}}"""
        val cancelled = PipraPayApiClient.parseVerifyPaymentResponse(cancelledJson, "PP88442213").getOrThrow()
        assertFalse(cancelled.isCompleted)
        assertEquals("cancelled", cancelled.status)
    }

    @Test
    fun extractPpIdFromUrl_extractsQueryAndPathFormats() {
        assertEquals(
            "PP_QUERY_771",
            PipraPayApiClient.extractPpIdFromUrl("https://fynplay.app.local/piprapay/success?pp_id=PP_QUERY_771&status=ok")
        )
        assertEquals(
            "PP_PATH_882",
            PipraPayApiClient.extractPpIdFromUrl("https://payment.jtblion.top/pay/PP_PATH_882")
        )
    }

    @Test
    fun creditVerifiedPipraPayDeposit_isAtomicAndStrictlyIdempotentByPpId() = runBlocking {
        val userId = db.userDao().insertReplace(
            UserEntity(
                username = "player_one",
                displayName = "Player One",
                passwordHash = "hash",
                salt = "test_salt",
                securityQuestion = "q",
                securityAnswerHash = "a",
                createdAt = System.currentTimeMillis()
            )
        )

        // First verified credit adds ৳500 to Tournament Wallet
        val firstCall = walletRepo.creditVerifiedPipraPayDeposit(
            userId = userId,
            ppId = "PP_IDEMPOTENT_001",
            verifiedAmount = 500.0,
            paymentMethod = "Nagad",
            senderNumber = "01811223344",
            gatewayTrxId = "NGD998877"
        ).getOrThrow()
        assertTrue(firstCall.second)
        assertEquals(500.0, firstCall.first.tournamentBalance, 0.001)

        // Replay / double-tap with the EXACT SAME pp_id MUST NOT double-credit!
        val duplicateCall = walletRepo.creditVerifiedPipraPayDeposit(
            userId = userId,
            ppId = "PP_IDEMPOTENT_001",
            verifiedAmount = 500.0,
            paymentMethod = "Nagad",
            senderNumber = "01811223344",
            gatewayTrxId = "NGD998877"
        ).getOrThrow()
        assertFalse(duplicateCall.second)
        assertEquals(500.0, duplicateCall.first.tournamentBalance, 0.001)

        // Verify audit request row & ledger entry were recorded exactly once
        val requests = db.playWalletRequestDao().observeByUser(userId).first()
        assertEquals(1, requests.size)
        assertEquals(WalletRequestStatus.APPROVED, requests.first().status)
        assertEquals(WalletPaymentChannel.NAGAD, requests.first().channel)
        assertEquals("PP:PP_IDEMPOTENT_001", requests.first().transactionId)
        assertTrue(requests.first().adminNote.contains("AUTO-VERIFIED (PipraPay"))

        val ledger = db.playWalletLedgerDao().observeByUser(userId).first()
        assertEquals(1, ledger.size)
        assertEquals(500.0, ledger.first().amountDelta, 0.001)
    }

    @Test
    fun pendingSessionStore_persistsScopesByUserAndClearsCleanly() {
        val session = PendingPipraPaySession(
            ppId = "PP_RECOVER_42",
            orderId = "FP-7-1700000000",
            checkoutUrl = "https://payment.jtblion.top/pay/PP_RECOVER_42",
            requestedAmount = 300.0,
            localUserId = 7L,
            baseUrl = "https://payment.jtblion.top",
            createdAtMillis = System.currentTimeMillis()
        )
        configRepo.savePendingSession(session)

        val loadedForUser7 = configRepo.loadPendingSession(forLocalUserId = 7L)
        assertNotNull(loadedForUser7)
        assertEquals("PP_RECOVER_42", loadedForUser7?.ppId)
        assertEquals(300.0, loadedForUser7?.requestedAmount ?: 0.0, 0.001)

        // Different local user must NOT see user 7's pending session
        assertNull(configRepo.loadPendingSession(forLocalUserId = 8L))

        configRepo.clearPendingSession()
        assertNull(configRepo.loadPendingSession(forLocalUserId = 7L))
    }

    @Test
    fun parseCreateChargeResponse_buildsCheckoutRedirectFallbackWhenUrlOmitted() {
        val ppIdOnlyJson = """{"status": true, "pp_id": "PP_REDIRECT_999"}"""
        val res = PipraPayApiClient.parseCreateChargeResponse(
            rawJson = ppIdOnlyJson,
            orderId = "FP-1-200",
            requestedAmount = 150.0,
            cleanBaseUrl = "https://payment.jtblion.top"
        ).getOrThrow()
        assertEquals("PP_REDIRECT_999", res.ppId)
        assertEquals("https://payment.jtblion.top/api/checkout/redirect?pp_id=PP_REDIRECT_999", res.checkoutUrl)
    }

    @Test
    fun parseRefundPaymentResponse_handlesSuccessAndFailure() {
        val okJson = """{"status": "refunded", "pp_id": "PP_REF_01", "message": "Refunded to customer"}"""
        val ok = PipraPayApiClient.parseRefundPaymentResponse(okJson, "PP_REF_01").getOrThrow()
        assertTrue(ok.refunded)
        assertEquals("PP_REF_01", ok.ppId)
        assertEquals("Refunded to customer", ok.message)

        val failJson = """{"status": false, "message": "Already refunded"}"""
        val fail = PipraPayApiClient.parseRefundPaymentResponse(failJson, "PP_REF_02").getOrThrow()
        assertFalse(fail.refunded)
        assertEquals("Already refunded", fail.message)
    }

    @Test
    fun pruneOldWalletHistory_autoDeletesAllTransactionsOlderThan30Days() = runBlocking {
        val userId = db.userDao().insertReplace(
            UserEntity(
                username = "history_tester",
                displayName = "History Tester",
                passwordHash = "hash",
                salt = "test_salt",
                securityQuestion = "q",
                securityAnswerHash = "a",
                createdAt = System.currentTimeMillis()
            )
        )
        val now = System.currentTimeMillis()
        val thirtyOneDaysAgo = now - (31L * 24L * 60L * 60L * 1000L)
        val twoDaysAgo = now - (2L * 24L * 60L * 60L * 1000L)

        // Insert 31-day-old Pending, Approved, and Rejected requests + 31-day-old ledger row
        db.playWalletRequestDao().insert(
            PlayWalletRequestEntity(
                ownerUserId = userId,
                usernameSnapshot = "history_tester",
                requestType = WalletRequestType.DEPOSIT,
                channel = WalletPaymentChannel.BKASH,
                amount = 100.0,
                accountNumber = "01700000001",
                transactionId = "OLD_PENDING",
                status = WalletRequestStatus.PENDING,
                createdAt = thirtyOneDaysAgo,
                updatedAt = thirtyOneDaysAgo
            )
        )
        db.playWalletRequestDao().insert(
            PlayWalletRequestEntity(
                ownerUserId = userId,
                usernameSnapshot = "history_tester",
                requestType = WalletRequestType.WITHDRAW,
                channel = WalletPaymentChannel.NAGAD,
                amount = 200.0,
                accountNumber = "01800000002",
                transactionId = "OLD_PAID",
                status = WalletRequestStatus.PAID,
                createdAt = thirtyOneDaysAgo,
                updatedAt = thirtyOneDaysAgo
            )
        )
        db.playWalletRequestDao().insert(
            PlayWalletRequestEntity(
                ownerUserId = userId,
                usernameSnapshot = "history_tester",
                requestType = WalletRequestType.DEPOSIT,
                channel = WalletPaymentChannel.ROCKET,
                amount = 50.0,
                accountNumber = "01900000003",
                transactionId = "OLD_FAILED",
                status = WalletRequestStatus.REJECTED,
                createdAt = thirtyOneDaysAgo,
                updatedAt = thirtyOneDaysAgo
            )
        )
        db.playWalletLedgerDao().insert(
            PlayWalletLedgerEntity(
                ownerUserId = userId,
                walletBucket = "TOURNAMENT",
                kind = WalletLedgerKind.DEPOSIT_APPROVED,
                amountDelta = 100.0,
                note = "Old ledger row",
                createdAt = thirtyOneDaysAgo
            )
        )

        // Insert fresh 2-day-old deposit & withdraw requests + fresh ledger row
        db.playWalletRequestDao().insert(
            PlayWalletRequestEntity(
                ownerUserId = userId,
                usernameSnapshot = "history_tester",
                requestType = WalletRequestType.DEPOSIT,
                channel = WalletPaymentChannel.BKASH,
                amount = 300.0,
                accountNumber = "01711111111",
                transactionId = "FRESH_DEPOSIT",
                status = WalletRequestStatus.APPROVED,
                createdAt = twoDaysAgo,
                updatedAt = twoDaysAgo
            )
        )
        db.playWalletRequestDao().insert(
            PlayWalletRequestEntity(
                ownerUserId = userId,
                usernameSnapshot = "history_tester",
                requestType = WalletRequestType.WITHDRAW,
                channel = WalletPaymentChannel.NAGAD,
                amount = 120.0,
                accountNumber = "01822222222",
                transactionId = "FRESH_WITHDRAW",
                status = WalletRequestStatus.PENDING,
                createdAt = twoDaysAgo,
                updatedAt = twoDaysAgo
            )
        )
        db.playWalletLedgerDao().insert(
            PlayWalletLedgerEntity(
                ownerUserId = userId,
                walletBucket = "TOURNAMENT",
                kind = WalletLedgerKind.DEPOSIT_APPROVED,
                amountDelta = 300.0,
                note = "Fresh ledger row",
                createdAt = twoDaysAgo
            )
        )

        val (prunedLedger, prunedRequests) = walletRepo.pruneOldWalletHistory(nowMillis = now)
        assertEquals(1, prunedLedger)
        // Old PAID + REJECTED are pruned; the old PENDING request is kept (its money is still held)
        assertEquals(2, prunedRequests)

        val remainingRequests = walletRepo.observeUserRequests(userId).first()
        assertEquals(3, remainingRequests.size)
        assertTrue(remainingRequests.any { it.transactionId == "OLD_PENDING" })
        assertTrue(remainingRequests.filter { it.status != WalletRequestStatus.PENDING }
            .all { it.createdAt >= now - PlayWalletRepository.WALLET_HISTORY_RETENTION_MS })
        assertTrue(remainingRequests.any { it.transactionId == "FRESH_DEPOSIT" })
        assertTrue(remainingRequests.any { it.transactionId == "FRESH_WITHDRAW" })

        val remainingLedger = walletRepo.observeLedger(userId).first()
        assertEquals(1, remainingLedger.size)
        assertEquals("Fresh ledger row", remainingLedger.first().note)
    }

    @Test
    fun sanitizeApiKey_stripsQuotesWhitespaceAndNewlines() {
        assertEquals("pp_live_abc123", PipraPayApiClient.sanitizeApiKey("  \"pp_live_abc123\" \n\r"))
        assertEquals("pp_live_xyz789", PipraPayApiClient.sanitizeApiKey("'pp_live_xyz789'"))
        assertTrue(PipraPayApiClient { "  \"pp_live_abc123\"\n" }.isApiKeyConfigured())
        assertFalse(PipraPayApiClient { "  \"\" \n" }.isApiKeyConfigured())
    }

    @Test
    fun formatGatewayError_translatesInvalidApiKeyAndNestedJson() {
        val directError = """{"code":"INVALID_API_KEY","message":"The API key provided is incorrect or invalid."}"""
        val formattedDirect = PipraPayApiClient.formatGatewayError(directError, 401, "Fallback")
        assertTrue(formattedDirect.contains("Invalid PipraPay API Key"))
        assertTrue(formattedDirect.contains("PIPRAPAY_API_KEY"))

        val nestedError = """{"status":false,"message":"{\"code\":\"INVALID_API_KEY\",\"message\":\"The API key provided is incorrect or invalid.\"}"}"""
        val formattedNested = PipraPayApiClient.formatGatewayError(nestedError, 400, "Fallback")
        assertTrue(formattedNested.contains("Invalid PipraPay API Key"))

        val regularNested = """{"status":false,"message":"{\"message\":\"Amount below minimum limit\"}"}"""
        assertEquals("Amount below minimum limit", PipraPayApiClient.formatGatewayError(regularNested, 400, "Fallback"))
    }

    @Test
    fun pendingSessionStore_persistsSelectedPaymentMethod() {
        val session = PendingPipraPaySession(
            ppId = "PP_METHOD_01",
            orderId = "FP-9-1700000123",
            checkoutUrl = "https://payment.jtblion.top/pay/PP_METHOD_01",
            requestedAmount = 250.0,
            localUserId = 9L,
            baseUrl = "https://payment.jtblion.top",
            selectedMethod = "bKash",
            createdAtMillis = System.currentTimeMillis()
        )
        configRepo.savePendingSession(session)

        val loaded = configRepo.loadPendingSession(forLocalUserId = 9L)
        assertNotNull(loaded)
        assertEquals("bKash", loaded?.selectedMethod)
    }
}
