package com.example

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CategoryEntity
import com.example.data.local.RecurringFrequency
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.local.WalletPaymentChannel
import com.example.data.repository.FinanceRepository
import com.example.domain.DateTimeUtil
import com.example.security.CryptoUtil
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FinanceAndSecurityAuditTest {

    @After
    fun idleLooper() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `changing password or resetting forgotten password keeps security answer verifiable`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val repo = FinanceRepository(context)
        repo.ensureInitialized()

        val username = "pw_audit_${System.currentTimeMillis()}"
        val user = repo.registerUser(username, "PassOne123", "Audit User", "Pet?", "Mango").getOrThrow()

        // Change password once
        val changeRes = repo.changePassword(user.id, "PassOne123", "PassTwo456")
        assertTrue(changeRes.isSuccess)

        // Security answer must STILL verify and allow forgotten password reset!
        val updatedUser = db.userDao().getById(user.id)!!
        assertTrue(CryptoUtil.verifySecret("mango", updatedUser.salt, updatedUser.securityAnswerHash))

        val resetRes = repo.resetForgottenPassword(username, "Mango", "PassThree789")
        assertTrue(resetRes.isSuccess)

        val finalUser = db.userDao().getById(user.id)!!
        assertTrue(CryptoUtil.verifySecret("PassThree789", finalUser.salt, finalUser.passwordHash))
        assertTrue(CryptoUtil.verifySecret("mango", finalUser.salt, finalUser.securityAnswerHash))

        repo.logout()
    }

    @Test
    fun `adminCreateUser creates user without overwriting current session or admin flag`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = FinanceRepository(context)
        repo.ensureInitialized()
        repo.prefs.setSession(999L, remember = true, isAdmin = true)

        val username = "admin_created_${System.currentTimeMillis()}"
        val res = repo.adminCreateUser(username, "UserPass1!", "Managed User", "City?", "Chittagong")
        assertTrue(res.isSuccess)

        val prefsAfter = repo.prefs.getSnapshot()
        assertEquals(999L, prefsAfter.currentUserId)
        assertTrue(prefsAfter.isAdminSession)

        repo.logout()
    }

    @Test
    fun `saveTransaction rejects zero negative and NaN amounts and adjusts balance on valid saves`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = FinanceRepository(context)
        repo.ensureInitialized()
        val user = repo.registerUser("tx_audit_${System.currentTimeMillis()}", "Pass123", "Tx User", "City?", "Dhaka").getOrThrow()
        val pid = repo.observeProfiles(user.id).first().first().id
        val acc = repo.observeAccounts(user.id, pid).first().first()
        val cat = repo.observeCategories(user.id, pid).first().first { it.type == TransactionType.EXPENSE }

        assertTrue(runCatching { repo.saveTransaction(TransactionEntity(ownerUserId = user.id, profileId = pid, type = TransactionType.EXPENSE, amount = 0.0, categoryId = cat.id, accountId = acc.id)) }.isFailure)
        assertTrue(runCatching { repo.saveTransaction(TransactionEntity(ownerUserId = user.id, profileId = pid, type = TransactionType.EXPENSE, amount = -50.0, categoryId = cat.id, accountId = acc.id)) }.isFailure)
        assertTrue(runCatching { repo.saveTransaction(TransactionEntity(ownerUserId = user.id, profileId = pid, type = TransactionType.EXPENSE, amount = Double.NaN, categoryId = cat.id, accountId = acc.id)) }.isFailure)

        val incomeCat = repo.observeCategories(user.id, pid).first().first { it.type == TransactionType.INCOME }
        val incId = repo.saveTransaction(TransactionEntity(ownerUserId = user.id, profileId = pid, type = TransactionType.INCOME, amount = 1000.0, categoryId = incomeCat.id, accountId = acc.id))
        val expId = repo.saveTransaction(TransactionEntity(ownerUserId = user.id, profileId = pid, type = TransactionType.EXPENSE, amount = 250.0, categoryId = cat.id, accountId = acc.id))
        assertTrue(incId > 0L && expId > 0L)

        val updatedAcc = repo.observeAccounts(user.id, pid).first().first { it.id == acc.id }
        assertEquals(750.0, updatedAcc.balance, 0.001)
        repo.logout()
    }

    @Test
    fun `date boundaries startOfWeek endOfMonth and endOfYear are strictly bounded`() {
        val now = System.currentTimeMillis()
        val weekStart = DateTimeUtil.startOfWeek(now)
        assertTrue(weekStart <= now)
        assertTrue(now - weekStart < 7L * 24L * 60L * 60L * 1000L)

        val monthStart = DateTimeUtil.startOfMonth(now)
        val monthEnd = DateTimeUtil.endOfMonth(now)
        assertTrue(monthStart <= now)
        assertTrue(monthEnd >= now)

        val yearStart = DateTimeUtil.startOfYear(now)
        val yearEnd = DateTimeUtil.endOfYear(now)
        assertTrue(yearStart <= monthStart)
        assertTrue(yearEnd >= monthEnd)
    }

    @Test
    fun `processDueRecurringRules executes due rules atomically without double charging on repeated runs`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val repo = FinanceRepository(context)
        repo.ensureInitialized()
        val user = repo.registerUser("rec_audit_${System.currentTimeMillis()}", "Pass123", "Rec User", "City?", "Khulna").getOrThrow()
        val pid = repo.observeProfiles(user.id).first().first().id
        val acc = repo.observeAccounts(user.id, pid).first().first()
        val cat = repo.observeCategories(user.id, pid).first().first { it.type == TransactionType.EXPENSE }

        db.recurringRuleDao().insert(
            RecurringRuleEntity(
                ownerUserId = user.id,
                profileId = pid,
                title = "Internet Bill",
                type = TransactionType.EXPENSE,
                amount = 500.0,
                categoryId = cat.id,
                accountId = acc.id,
                frequency = RecurringFrequency.MONTHLY,
                nextRunAt = System.currentTimeMillis() - 60_000L,
                isActive = true
            )
        )

        val firstProcessed = repo.processDueRecurringRules()
        val secondProcessed = repo.processDueRecurringRules()
        assertEquals(1, firstProcessed)
        assertEquals(0, secondProcessed)

        val internetTxs = repo.observeTransactions(user.id, pid).first().filter { it.note.contains("Internet Bill") }
        assertEquals(1, internetTxs.size)
        repo.logout()
    }

    @Test
    fun `play wallet deposit rejects duplicate transactionId and NaN amount`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = FinanceRepository(context)
        repo.ensureInitialized()
        val user = repo.registerUser("wallet_audit_${System.currentTimeMillis()}", "Pass123", "Wallet User", "City?", "Barishal").getOrThrow()

        val trx = "TRX_AUDIT_${System.currentTimeMillis()}"
        val nanRes = repo.playWalletRepo.submitDepositRequest(user.id, WalletPaymentChannel.BKASH, Double.NaN, "01711111111", trx)
        assertTrue(nanRes.isFailure)

        val okRes = repo.playWalletRepo.submitDepositRequest(user.id, WalletPaymentChannel.BKASH, 100.0, "01711111111", trx)
        assertTrue(okRes.isSuccess)

        val dupRes = repo.playWalletRepo.submitDepositRequest(user.id, WalletPaymentChannel.BKASH, 100.0, "01711111111", trx)
        assertTrue(dupRes.isFailure)
        repo.logout()
    }
}
