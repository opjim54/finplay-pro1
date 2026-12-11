package com.example.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.WalletPaymentChannel
import com.example.data.repository.FinanceRepository
import com.example.payment.piprapay.PipraPayUiPhase
import com.example.ui.viewmodel.PlayEarnViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityShieldEnforcementTest {

    @After
    fun tearDown() {
        SecurityShield.setAuditOverrideForTesting(null)
        SecurityShield.resetAdminAttempts()
    }

    @Test
    fun `clean device report allows critical operations and reports fortified score`() {
        val clean = SecurityAuditReport(
            isDebuggerAttached = false,
            isRootIndicatorFound = false,
            isTestKeysBuild = false,
            isHookFrameworkDetected = false,
            isPackageTampered = false,
            isReleaseBuild = true,
            isDefaultAdminRotated = true,
            screenShieldEnabled = true
        )
        assertFalse(clean.shouldShowRuntimeWarning)
        assertFalse(clean.restrictCriticalOperations)
        assertTrue(clean.detectedRiskReasons.isEmpty())
        assertEquals("", clean.restrictionSummary)
        assertEquals(100, clean.integrityScore)
        assertEquals("FORTIFIED", clean.statusLabel)
    }

    @Test
    fun `rooted hooked or tampered reports trigger warning and active restrictions`() {
        val rooted = SecurityAuditReport(
            isDebuggerAttached = false,
            isRootIndicatorFound = true,
            isTestKeysBuild = false
        )
        assertTrue(rooted.shouldShowRuntimeWarning)
        assertTrue(rooted.restrictCriticalOperations)
        assertTrue(rooted.detectedRiskReasons.any { it.contains("Root", ignoreCase = true) })
        assertTrue(rooted.restrictionSummary.contains("rooted", ignoreCase = true))

        val hooked = SecurityAuditReport(
            isDebuggerAttached = false,
            isRootIndicatorFound = false,
            isTestKeysBuild = false,
            isHookFrameworkDetected = true
        )
        assertTrue(hooked.shouldShowRuntimeWarning)
        assertTrue(hooked.restrictCriticalOperations)
        assertTrue(hooked.restrictionSummary.contains("hooking", ignoreCase = true))

        val tampered = SecurityAuditReport(
            isDebuggerAttached = false,
            isRootIndicatorFound = false,
            isTestKeysBuild = false,
            isPackageTampered = true
        )
        assertTrue(tampered.shouldShowRuntimeWarning)
        assertTrue(tampered.restrictCriticalOperations)
        assertTrue(tampered.restrictionSummary.contains("tampering", ignoreCase = true))

        val releaseDebugger = SecurityAuditReport(
            isDebuggerAttached = true,
            isRootIndicatorFound = false,
            isTestKeysBuild = false,
            isReleaseBuild = true
        )
        assertTrue(releaseDebugger.shouldShowRuntimeWarning)
        assertTrue(releaseDebugger.restrictCriticalOperations)
    }

    @Test
    fun `admin brute force lockout persists and resets cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SecurityShield.init(context)
        SecurityShield.resetAdminAttempts()
        assertEquals(0L, SecurityShield.remainingAdminLockoutSeconds())

        repeat(4) {
            assertEquals(0L, SecurityShield.recordFailedAdminAttempt())
        }
        val lockSeconds = SecurityShield.recordFailedAdminAttempt()
        assertTrue(lockSeconds >= 60L)
        assertTrue(SecurityShield.remainingAdminLockoutSeconds() > 0L)

        // Re-initializing reads persisted lockout back from SharedPreferences
        SecurityShield.init(context)
        assertTrue(SecurityShield.remainingAdminLockoutSeconds() > 0L)

        SecurityShield.resetAdminAttempts()
        assertEquals(0L, SecurityShield.remainingAdminLockoutSeconds())
    }

    @Test
    fun `password strength evaluator differentiates weak and strong admin passkeys`() {
        val weak = SecurityShield.evaluatePasswordStrength("1234")
        assertFalse(weak.isStrongEnough)

        val strong = SecurityShield.evaluatePasswordStrength("FinPlay#2026Pro!")
        assertTrue(strong.isStrongEnough)
        assertEquals("Strong", strong.label)
    }

    @Test
    fun `play earn viewmodel actively restricts wallet and game actions on rooted device`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rootedReport = SecurityAuditReport(
            isDebuggerAttached = false,
            isRootIndicatorFound = true,
            isTestKeysBuild = false,
            isReleaseBuild = true
        )
        SecurityShield.setAuditOverrideForTesting(rootedReport)

        val repo = FinanceRepository(context)
        val vm = PlayEarnViewModel(context, repo)

        assertTrue(vm.securityAudit.value.restrictCriticalOperations)
        assertNull(vm.securityRestrictionAlert.value)

        var depositSucceeded = false
        vm.submitDeposit(WalletPaymentChannel.BKASH, 500.0, "01700000000", "TRX12345") {
            depositSucceeded = true
        }
        assertFalse(depositSucceeded)
        assertNotNull(vm.securityRestrictionAlert.value)
        assertTrue(vm.feedbackMessage.value.orEmpty().contains("Wallet deposit blocked"))

        vm.dismissSecurityRestrictionAlert()
        assertNull(vm.securityRestrictionAlert.value)

        var withdrawSucceeded = false
        vm.submitWithdraw(WalletPaymentChannel.NAGAD, 200.0, "01700000000") {
            withdrawSucceeded = true
        }
        assertFalse(withdrawSucceeded)
        assertNotNull(vm.securityRestrictionAlert.value)
        assertTrue(vm.feedbackMessage.value.orEmpty().contains("Wallet withdrawal blocked"))

        var transferSucceeded = false
        vm.transferTournamentToGame(100.0) { transferSucceeded = true }
        assertFalse(transferSucceeded)
        assertTrue(vm.feedbackMessage.value.orEmpty().contains("Wallet transfer blocked"))

        var pipraOpened = false
        vm.startPipraPayDeposit(250.0, "Tester", "01700000000", "bKash") {
            pipraOpened = true
        }
        assertFalse(pipraOpened)
        assertEquals(PipraPayUiPhase.IDLE, vm.pipraPayUiState.value.phase)
        assertTrue(vm.pipraPayUiState.value.errorMessage.orEmpty().contains("Auto deposit blocked"))

        var tournamentEntered = false
        vm.enterTournamentMatch("LUDO", 50.0) { tournamentEntered = true }
        assertFalse(tournamentEntered)
        assertTrue(vm.feedbackMessage.value.orEmpty().contains("Game & tournament entry blocked"))

        vm.createOnlineRoom("CHESS", false, 20.0)
        assertNull(vm.activeRoomCode.value)
        assertTrue(vm.feedbackMessage.value.orEmpty().contains("Online multiplayer blocked"))
    }
}
