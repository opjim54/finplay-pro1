package com.example

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupArchiveCodec
import com.example.data.backup.BackupArchiveException
import com.example.data.backup.BackupScheduleFrequency
import com.example.data.backup.BackupScheduler
import com.example.data.backup.FullBackupSnapshot
import com.example.data.backup.GoogleDriveClient
import com.example.data.backup.ProgressRequestBody
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.AdminEarningEntity
import com.example.data.local.AiProviderEntity
import com.example.data.local.AiProviderKind
import com.example.data.local.AppConfigEntity
import com.example.data.local.AppDatabase
import com.example.data.local.PlayWalletEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.local.UserEntity
import com.example.data.repository.FinanceRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleDriveBackupSystemTest {

    @After
    fun idleLooper() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun sampleSnapshot(): FullBackupSnapshot {
        return FullBackupSnapshot(
            ownerUserId = 7L,
            appVersion = "3.0",
            users = listOf(
                UserEntity(
                    id = 7L,
                    username = "alice",
                    passwordHash = "secret_hash_value",
                    salt = "secret_salt_value",
                    displayName = "Alice",
                    securityQuestion = "City?",
                    securityAnswerHash = "secret_answer_hash"
                )
            ),
            accounts = listOf(
                AccountEntity(
                    id = 11L,
                    ownerUserId = 7L,
                    name = "Bkash",
                    type = AccountType.BKASH,
                    balance = 2500.0,
                    initialBalance = 2500.0
                )
            ),
            transactions = listOf(
                TransactionEntity(
                    id = 101L,
                    ownerUserId = 7L,
                    type = TransactionType.EXPENSE,
                    amount = 420.5,
                    categoryId = 1L,
                    accountId = 11L,
                    note = "Groceries"
                )
            ),
            aiProviders = listOf(
                AiProviderEntity(
                    id = 3L,
                    ownerUserId = 7L,
                    name = "Gemini",
                    providerKind = AiProviderKind.GEMINI,
                    baseUrl = "https://generativelanguage.googleapis.com",
                    apiKey = "AIzaSySecretKeyShouldBeStripped",
                    modelName = "gemini-2.5-flash"
                )
            ),
            appConfig = listOf(
                AppConfigEntity("admin_key_hash", "should_not_export")
            ),
            playWallets = listOf(
                PlayWalletEntity(
                    ownerUserId = 7L,
                    gameBalance = 9999.0,
                    tournamentBalance = 5000.0
                )
            ),
            adminEarnings = listOf(
                AdminEarningEntity(
                    id = 1L,
                    gameId = "LUDO",
                    sourceType = "INBUILT_MATCH",
                    referenceTitle = "Commission",
                    commissionAmount = 100.0
                )
            )
        )
    }

    @Test
    fun `user backup sanitization strips credentials api keys admin config and game wallets`() {
        val sanitized = BackupArchiveCodec.sanitizeSnapshotForUserBackup(sampleSnapshot())
        assertEquals("USER_BACKUP", sanitized.scope)
        val user = sanitized.users.single()
        assertEquals("", user.passwordHash)
        assertEquals("", user.salt)
        assertEquals("", user.securityAnswerHash)
        assertEquals("", sanitized.aiProviders.single().apiKey)
        assertTrue(sanitized.appConfig.isEmpty())
        assertTrue(sanitized.playWallets.isEmpty())
        assertTrue(sanitized.playWalletRequests.isEmpty())
        assertTrue(sanitized.playWalletLedger.isEmpty())
        assertTrue(sanitized.adminEarnings.isEmpty())
        // User finance records remain intact
        assertEquals(2500.0, sanitized.accounts.single().balance, 0.001)
        assertEquals(420.5, sanitized.transactions.single().amount, 0.001)
    }

    @Test
    fun `archive v2 gzip round trip verifies manifest counts and sha256 checksum`() {
        val snap = sampleSnapshot()
        val encoded = BackupArchiveCodec.encode(
            snapshot = snap,
            appVersion = "3.0",
            accountEmail = "alice@gmail.com",
            passphrase = null,
            isAdminMaster = false
        )
        assertTrue(BackupArchiveCodec.isV2Archive(encoded.archiveJson))
        assertEquals(64, encoded.manifest.sha256Checksum.length)
        assertFalse(encoded.manifest.encrypted)
        assertEquals(1, encoded.manifest.recordCounts["accounts"])
        assertEquals(1, encoded.manifest.recordCounts["transactions"])

        val manifestOnly = BackupArchiveCodec.inspectManifest(encoded.archiveJson).getOrThrow()
        assertEquals("alice@gmail.com", manifestOnly.accountEmail)

        val decoded = BackupArchiveCodec.decode(encoded.archiveJson).getOrThrow()
        assertTrue(decoded.checksumVerified)
        assertFalse(decoded.isLegacyFormat)
        assertEquals(1, decoded.snapshot.transactions.size)
        assertEquals("Groceries", decoded.snapshot.transactions.single().note)
    }

    @Test
    fun `encrypted archive requires passphrase rejects wrong key detects tamper and never stores key`() {
        val snap = sampleSnapshot()
        val secretPass = "FinPlay@2026Strong!"
        val encoded = BackupArchiveCodec.encode(
            snapshot = snap,
            appVersion = "3.0",
            accountEmail = "alice@gmail.com",
            passphrase = secretPass,
            isAdminMaster = false
        )

        assertTrue(encoded.manifest.encrypted)
        assertFalse(encoded.archiveJson.contains(secretPass))

        val missingErr = BackupArchiveCodec.decode(encoded.archiveJson, passphrase = null).exceptionOrNull()
        assertTrue(missingErr is BackupArchiveException)
        assertEquals("PASSPHRASE_REQUIRED", (missingErr as BackupArchiveException).code)

        val wrongErr = BackupArchiveCodec.decode(encoded.archiveJson, passphrase = "WrongPassword").exceptionOrNull()
        assertTrue(wrongErr is BackupArchiveException)
        assertEquals("INVALID_PASSPHRASE", (wrongErr as BackupArchiveException).code)

        val decoded = BackupArchiveCodec.decode(encoded.archiveJson, passphrase = secretPass).getOrThrow()
        assertEquals("Groceries", decoded.snapshot.transactions.single().note)

        // Tamper with payloadBase64 on an unencrypted archive -> triggers CHECKSUM_MISMATCH or CORRUPT_BACKUP
        val plain = BackupArchiveCodec.encode(snap, "3.0", "alice@gmail.com", null, false)
        val tampered = plain.archiveJson.replace(
            plain.manifest.sha256Checksum,
            "0".repeat(64)
        )
        val tamperErr = BackupArchiveCodec.decode(tampered).exceptionOrNull()
        assertTrue(tamperErr is BackupArchiveException)
        assertEquals("CHECKSUM_MISMATCH", (tamperErr as BackupArchiveException).code)
    }

    @Test
    fun `progress request body streams in chunks and emits monotonic percentages up to 100`() {
        val payload = ByteArray(25_000) { (it % 127).toByte() }
        val progressEvents = mutableListOf<Triple<Long, Long, Int>>()
        val body = ProgressRequestBody(
            content = payload,
            mediaType = "application/json; charset=utf-8".toMediaType(),
            chunkSize = 4096
        ) { sent, total, pct ->
            progressEvents += Triple(sent, total, pct)
        }

        val sink = Buffer()
        body.writeTo(sink)
        assertEquals(payload.size.toLong(), sink.size)
        assertTrue(progressEvents.size >= 4)
        assertEquals(payload.size.toLong(), progressEvents.last().first)
        assertEquals(100, progressEvents.last().third)
        for (i in 1 until progressEvents.size) {
            assertTrue(progressEvents[i].first >= progressEvents[i - 1].first)
            assertTrue(progressEvents[i].third >= progressEvents[i - 1].third)
        }
    }

    @Test
    fun `google drive http error diagnostics classify 401 403 429 and 5xx clearly`() {
        assertTrue(GoogleDriveClient.diagnoseDriveHttpError(401, "").contains("401"))
        assertTrue(
            GoogleDriveClient.diagnoseDriveHttpError(403, """{"error":{"errors":[{"reason":"accessNotConfigured"}]}}""")
                .contains("not enabled", ignoreCase = true)
        )
        assertTrue(
            GoogleDriveClient.diagnoseDriveHttpError(403, """{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""")
                .contains("quota", ignoreCase = true)
        )
        assertTrue(
            GoogleDriveClient.diagnoseDriveHttpError(403, """{"error":{"errors":[{"reason":"insufficientPermissions"}]}}""")
                .contains("permissions", ignoreCase = true)
        )
        assertTrue(GoogleDriveClient.diagnoseDriveHttpError(429, "").contains("429"))
        assertTrue(GoogleDriveClient.diagnoseDriveHttpError(503, "").contains("503"))
    }

    @Test
    fun `backup scheduler computes next timestamps accurately for off daily and weekly`() {
        val now = 1_750_000_000_000L
        assertEquals(0L, BackupScheduler.computeNextScheduledTimestamp(BackupScheduleFrequency.OFF, now))
        assertEquals(now + 24L * 60L * 60L * 1000L, BackupScheduler.computeNextScheduledTimestamp(BackupScheduleFrequency.DAILY, now))
        assertEquals(now + 7L * 24L * 60L * 60L * 1000L, BackupScheduler.computeNextScheduledTimestamp(BackupScheduleFrequency.WEEKLY, now))
    }

    @Test
    fun `user restore preserves play wallets and local password hash while saving pre restore safety snapshot and rolling back on failure`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getInstance(context)
        val repo = FinanceRepository(context)
        repo.ensureInitialized()

        val username = "restore_guard_${System.currentTimeMillis()}"
        val user = repo.registerUser(username, "MySecretPass!", "Restore User", "City?", "Sylhet").getOrThrow()
        val originalPasswordHash = db.userDao().getById(user.id)!!.passwordHash
        val profileId = repo.observeProfiles(user.id).first().first().id
        val account = repo.observeAccounts(user.id, profileId).first().first()

        // Seed existing authoritative Play Wallet balance that a user backup MUST NOT overwrite
        db.playWalletDao().upsert(
            PlayWalletEntity(
                ownerUserId = user.id,
                gameBalance = 1234.0,
                tournamentBalance = 567.0
            )
        )

        // Create a transaction, encode a sanitized user backup, then add a newer local transaction
        repo.saveTransaction(
            TransactionEntity(
                ownerUserId = user.id,
                profileId = profileId,
                type = TransactionType.EXPENSE,
                amount = 150.0,
                categoryId = repo.observeCategories(user.id, profileId).first().first().id,
                accountId = account.id,
                note = "Backed up coffee"
            )
        )
        val snapBeforeExtra = repo.buildFullDatabaseSnapshot("USER_BACKUP")
        val archive = BackupArchiveCodec.encode(snapBeforeExtra, "3.0", "guard@gmail.com", null, isAdminMaster = false)

        repo.saveTransaction(
            TransactionEntity(
                ownerUserId = user.id,
                profileId = profileId,
                type = TransactionType.EXPENSE,
                amount = 999.0,
                categoryId = repo.observeCategories(user.id, profileId).first().first().id,
                accountId = account.id,
                note = "Unsaved extra tx"
            )
        )
        assertEquals(2, repo.observeTransactions(user.id, profileId).first().size)

        // Restore sanitized user backup -> extra tx disappears, Play Wallet & password hash stay intact, safety file created
        val restoreRes = repo.restoreFromArchivePayload(
            rawPayload = archive.archiveJson,
            passphrase = null,
            sourceLabel = "UnitTest",
            allowAdminTables = false
        )
        assertTrue(restoreRes.isSuccess)
        val restoredTxs = repo.observeTransactions(user.id, profileId).first()
        assertEquals(1, restoredTxs.size)
        assertEquals("Backed up coffee", restoredTxs.single().note)

        val preservedWallet = db.playWalletDao().getByUserOnce(user.id)!!
        assertEquals(1234.0, preservedWallet.gameBalance, 0.001)
        assertEquals(567.0, preservedWallet.tournamentBalance, 0.001)
        assertEquals(originalPasswordHash, db.userDao().getById(user.id)!!.passwordHash)

        val safetyFile = File(context.filesDir, "backups/pre_restore_safety.fpb")
        assertTrue(safetyFile.exists() && safetyFile.length() > 0L)

        // Corrupt payload must fail safely and leave restored tx intact
        val corruptFail = repo.restoreFromArchivePayload("{bad json", null, "CorruptTest", allowAdminTables = false)
        assertTrue(corruptFail.isFailure)
        assertEquals(1, repo.observeTransactions(user.id, profileId).first().size)

        repo.logout()
    }
}
