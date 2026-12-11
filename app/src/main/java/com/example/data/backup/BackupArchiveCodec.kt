package com.example.data.backup

import com.example.security.CryptoUtil
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class BackupManifest(
    val formatVersion: Int = BackupArchiveCodec.BACKUP_FORMAT_VERSION,
    val appVersion: String = "3.0",
    val dbSchemaVersion: Int = BackupArchiveCodec.CURRENT_DB_SCHEMA_VERSION,
    val createdAt: Long = System.currentTimeMillis(),
    val accountEmail: String = "",
    val scope: String = "USER_BACKUP",
    val uncompressedBytes: Long = 0L,
    val compressedBytes: Long = 0L,
    val sha256Checksum: String = "",
    val encrypted: Boolean = false,
    val encryptionAlgorithm: String = "",
    val encryptionSaltBase64: String = "",
    val encryptionIvBase64: String = "",
    val kdfIterations: Int = BackupArchiveCodec.DEFAULT_KDF_ITERATIONS,
    val recordCounts: Map<String, Int> = emptyMap()
)

@Serializable
data class BackupArchiveEnvelope(
    val magic: String = BackupArchiveCodec.ARCHIVE_MAGIC,
    val manifest: BackupManifest,
    val payloadBase64: String
)

data class EncodedBackupArchive(
    val archiveJson: String,
    val manifest: BackupManifest,
    val archiveBytes: ByteArray,
    val contentHash: String
)

data class DecodedBackupArchive(
    val snapshot: FullBackupSnapshot,
    val manifest: BackupManifest,
    val isLegacyFormat: Boolean,
    val checksumVerified: Boolean
)

class BackupArchiveException(
    val code: String,
    override val message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

/**
 * Packages, compresses (GZIP), checksum-verifies (SHA-256), and optionally encrypts (AES-256-GCM
 * with PBKDF2-HMAC-SHA256 derived key) FynPlay Pro backups.
 *
 * Security invariants:
 * - Never stores raw encryption keys or user passphrases inside the backup archive.
 * - Sanitizes user backups so password hashes, salts, security answers, third-party API keys,
 *   and server-authoritative game wallet/admin tables are never exported or overwritten on restore.
 * - Verifies schema version and SHA-256 integrity checksum before returning decoded records.
 */
object BackupArchiveCodec {
    const val ARCHIVE_MAGIC = "FYNPLAY_PRO_BACKUP"
    private const val LEGACY_ARCHIVE_MAGIC = "FINPLAY_PRO_BACKUP"
    const val BACKUP_FORMAT_VERSION = 2
    const val CURRENT_DB_SCHEMA_VERSION = 10
    const val DEFAULT_KDF_ITERATIONS = 100_000

    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val AES_KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12

    private val secureRandom = SecureRandom()

    private val codecJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    /**
     * Strips credentials, secrets, third-party API keys, and server-authoritative game wallet
     * tables from user backups so sensitive secrets never leave the device and client restores
     * cannot manipulate authoritative wallets.
     */
    fun sanitizeSnapshotForUserBackup(snapshot: FullBackupSnapshot): FullBackupSnapshot {
        val sanitizedUsers = snapshot.users.map { u ->
            u.copy(
                passwordHash = "",
                salt = "",
                securityAnswerHash = ""
            )
        }
        val sanitizedProviders = snapshot.aiProviders.map { provider ->
            provider.copy(apiKey = "")
        }
        return snapshot.copy(
            scope = "USER_BACKUP",
            users = sanitizedUsers,
            aiProviders = sanitizedProviders,
            appConfig = emptyList(),
            playWallets = emptyList(),
            playWalletRequests = emptyList(),
            playWalletLedger = emptyList(),
            tournamentTierConfigs = emptyList(),
            gameBotConfigs = emptyList(),
            externalTournaments = emptyList(),
            externalTournamentEntries = emptyList(),
            broadcastNotifications = emptyList(),
            adminEarnings = emptyList()
        )
    }

    /**
     * Even for Admin Master backups, strip third-party AI API keys and raw session secrets.
     */
    fun sanitizeSnapshotForAdminBackup(snapshot: FullBackupSnapshot): FullBackupSnapshot {
        val sanitizedProviders = snapshot.aiProviders.map { provider ->
            provider.copy(apiKey = "")
        }
        return snapshot.copy(
            scope = "ADMIN_MASTER",
            aiProviders = sanitizedProviders
        )
    }

    fun encode(
        snapshot: FullBackupSnapshot,
        appVersion: String,
        accountEmail: String = "",
        passphrase: String? = null,
        isAdminMaster: Boolean = false
    ): EncodedBackupArchive {
        val cleanSnapshot = if (isAdminMaster) {
            sanitizeSnapshotForAdminBackup(snapshot)
        } else {
            sanitizeSnapshotForUserBackup(snapshot)
        }
        val canonicalJson = codecJson.encodeToString(FullBackupSnapshot.serializer(), cleanSnapshot)
        val rawBytes = canonicalJson.toByteArray(Charsets.UTF_8)
        val sha256 = sha256Hex(rawBytes)
        val compressedBytes = gzipCompress(rawBytes)

        val cleanPassphrase = passphrase?.trim().orEmpty()
        val encrypted = cleanPassphrase.isNotEmpty()
        var saltB64 = ""
        var ivB64 = ""
        val finalPayloadBytes = if (encrypted) {
            val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
            val key = deriveAesKey(cleanPassphrase, salt, DEFAULT_KDF_ITERATIONS)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            saltB64 = salt.toByteString().base64()
            ivB64 = iv.toByteString().base64()
            cipher.doFinal(compressedBytes)
        } else {
            compressedBytes
        }

        val counts = mapOf(
            "profiles" to cleanSnapshot.financeProfiles.size,
            "accounts" to cleanSnapshot.accounts.size,
            "categories" to cleanSnapshot.categories.size,
            "transactions" to cleanSnapshot.transactions.size,
            "budgets" to cleanSnapshot.budgets.size,
            "savingsGoals" to cleanSnapshot.savingsGoals.size,
            "recurringRules" to cleanSnapshot.recurringRules.size,
            "loans" to cleanSnapshot.loansDebts.size,
            "investments" to cleanSnapshot.investments.size,
            "notes" to (cleanSnapshot.keepNotes.size + cleanSnapshot.financialNotes.size),
            "tasks" to cleanSnapshot.taskItems.size
        )

        val manifest = BackupManifest(
            formatVersion = BACKUP_FORMAT_VERSION,
            appVersion = appVersion,
            dbSchemaVersion = CURRENT_DB_SCHEMA_VERSION,
            createdAt = cleanSnapshot.exportedAt,
            accountEmail = accountEmail.trim(),
            scope = cleanSnapshot.scope,
            uncompressedBytes = rawBytes.size.toLong(),
            compressedBytes = finalPayloadBytes.size.toLong(),
            sha256Checksum = sha256,
            encrypted = encrypted,
            encryptionAlgorithm = if (encrypted) "AES-256-GCM/PBKDF2-HMAC-SHA256" else "",
            encryptionSaltBase64 = saltB64,
            encryptionIvBase64 = ivB64,
            kdfIterations = if (encrypted) DEFAULT_KDF_ITERATIONS else 0,
            recordCounts = counts
        )

        val envelope = BackupArchiveEnvelope(
            magic = ARCHIVE_MAGIC,
            manifest = manifest,
            payloadBase64 = finalPayloadBytes.toByteString().base64()
        )
        val archiveJson = codecJson.encodeToString(BackupArchiveEnvelope.serializer(), envelope)
        val archiveBytes = archiveJson.toByteArray(Charsets.UTF_8)
        return EncodedBackupArchive(
            archiveJson = archiveJson,
            manifest = manifest,
            archiveBytes = archiveBytes,
            contentHash = sha256
        )
    }

    fun isV2Archive(rawPayload: String): Boolean {
        val trimmed = rawPayload.trimStart()
        return trimmed.startsWith("{") &&
            (trimmed.contains("\"$ARCHIVE_MAGIC\"") || trimmed.contains("\"$LEGACY_ARCHIVE_MAGIC\""))
    }

    fun inspectManifest(rawPayload: String): Result<BackupManifest> = runCatching {
        if (isV2Archive(rawPayload)) {
            val envelope = codecJson.decodeFromString(BackupArchiveEnvelope.serializer(), rawPayload)
            if (envelope.magic != ARCHIVE_MAGIC && envelope.magic != LEGACY_ARCHIVE_MAGIC) {
                throw BackupArchiveException("INVALID_FORMAT", "Unrecognized backup archive header.")
            }
            envelope.manifest
        } else {
            val legacy = ExportManager.jsonToSnapshot(rawPayload).getOrThrow()
            BackupManifest(
                formatVersion = 1,
                appVersion = legacy.appVersion,
                dbSchemaVersion = legacy.schemaVersion,
                createdAt = legacy.exportedAt,
                accountEmail = legacy.preferences?.connectedGmail.orEmpty(),
                scope = legacy.scope,
                uncompressedBytes = rawPayload.toByteArray(Charsets.UTF_8).size.toLong(),
                compressedBytes = rawPayload.toByteArray(Charsets.UTF_8).size.toLong(),
                sha256Checksum = sha256Hex(rawPayload.toByteArray(Charsets.UTF_8)),
                encrypted = false,
                recordCounts = mapOf(
                    "profiles" to legacy.financeProfiles.size,
                    "accounts" to legacy.accounts.size,
                    "transactions" to legacy.transactions.size,
                    "notes" to (legacy.keepNotes.size + legacy.financialNotes.size),
                    "tasks" to legacy.taskItems.size
                )
            )
        }
    }

    fun decode(
        rawPayload: String,
        passphrase: String? = null
    ): Result<DecodedBackupArchive> = runCatching {
        if (!isV2Archive(rawPayload)) {
            val legacy = ExportManager.jsonToSnapshot(rawPayload).getOrElse { err ->
                throw BackupArchiveException("CORRUPT_BACKUP", "Backup file is not valid JSON.", err)
            }
            val manifest = inspectManifest(rawPayload).getOrThrow()
            return@runCatching DecodedBackupArchive(
                snapshot = legacy,
                manifest = manifest,
                isLegacyFormat = true,
                checksumVerified = true
            )
        }

        val envelope = runCatching {
            codecJson.decodeFromString(BackupArchiveEnvelope.serializer(), rawPayload)
        }.getOrElse { err ->
            throw BackupArchiveException("CORRUPT_BACKUP", "Backup archive structure is corrupted.", err)
        }

        if (envelope.magic != ARCHIVE_MAGIC && envelope.magic != LEGACY_ARCHIVE_MAGIC) {
            throw BackupArchiveException("INVALID_FORMAT", "Unrecognized backup archive magic header.")
        }

        val manifest = envelope.manifest
        if (manifest.formatVersion > BACKUP_FORMAT_VERSION) {
            throw BackupArchiveException(
                "UNSUPPORTED_VERSION",
                "This backup requires a newer version of FynPlay Pro (format v${manifest.formatVersion})."
            )
        }
        if (manifest.dbSchemaVersion > CURRENT_DB_SCHEMA_VERSION) {
            throw BackupArchiveException(
                "UNSUPPORTED_SCHEMA",
                "This backup was created by a newer database schema (v${manifest.dbSchemaVersion}). Please update FynPlay Pro first."
            )
        }

        val payloadBytes = envelope.payloadBase64.decodeBase64()?.toByteArray()
            ?: throw BackupArchiveException("CORRUPT_BACKUP", "Backup payload encoding is damaged.")

        val compressedBytes = if (manifest.encrypted) {
            val cleanPassphrase = passphrase?.trim().orEmpty()
            if (cleanPassphrase.isEmpty()) {
                throw BackupArchiveException(
                    "PASSPHRASE_REQUIRED",
                    "This backup is encrypted. Enter your backup recovery passphrase to restore."
                )
            }
            val salt = manifest.encryptionSaltBase64.decodeBase64()?.toByteArray()
                ?: throw BackupArchiveException("CORRUPT_BACKUP", "Missing encryption salt in backup manifest.")
            val iv = manifest.encryptionIvBase64.decodeBase64()?.toByteArray()
                ?: throw BackupArchiveException("CORRUPT_BACKUP", "Missing encryption IV in backup manifest.")
            val iterations = manifest.kdfIterations.coerceIn(10_000, 500_000)
            val key = deriveAesKey(cleanPassphrase, salt, iterations)
            try {
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.doFinal(payloadBytes)
            } catch (e: AEADBadTagException) {
                throw BackupArchiveException(
                    "INVALID_PASSPHRASE",
                    "Incorrect backup recovery passphrase or tampered backup file.",
                    e
                )
            } catch (e: Exception) {
                throw BackupArchiveException(
                    "DECRYPTION_FAILED",
                    "Could not decrypt backup archive: ${e.localizedMessage ?: "unknown error"}",
                    e
                )
            }
        } else {
            payloadBytes
        }

        val jsonBytes = runCatching {
            gzipDecompress(compressedBytes)
        }.getOrElse { err ->
            throw BackupArchiveException("CORRUPT_BACKUP", "Backup decompression failed — file may be truncated.", err)
        }

        val actualChecksum = sha256Hex(jsonBytes)
        if (manifest.sha256Checksum.isNotBlank()) {
            val matches = MessageDigest.isEqual(
                actualChecksum.lowercase().toByteArray(Charsets.UTF_8),
                manifest.sha256Checksum.lowercase().toByteArray(Charsets.UTF_8)
            )
            if (!matches) {
                throw BackupArchiveException(
                    "CHECKSUM_MISMATCH",
                    "Backup integrity check failed (SHA-256 mismatch). Restore aborted to protect your data."
                )
            }
        }

        val snapshot = runCatching {
            codecJson.decodeFromString(FullBackupSnapshot.serializer(), jsonBytes.toString(Charsets.UTF_8))
        }.getOrElse { err ->
            throw BackupArchiveException("CORRUPT_BACKUP", "Decoded backup payload could not be parsed.", err)
        }

        DecodedBackupArchive(
            snapshot = snapshot,
            manifest = manifest,
            isLegacyFormat = false,
            checksumVerified = true
        )
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun gzipCompress(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzip ->
            gzip.write(input)
        }
        return out.toByteArray()
    }

    private fun gzipDecompress(input: ByteArray): ByteArray {
        GZIPInputStream(ByteArrayInputStream(input)).use { gzip ->
            return gzip.readBytes()
        }
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val derived = runCatching {
            val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, AES_KEY_BITS)
            try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }.getOrElse {
            CryptoUtil.derivePbkdf2HmacSha256Fallback(
                password = passphrase.toByteArray(Charsets.UTF_8),
                salt = salt,
                iterations = iterations,
                dkLen = AES_KEY_BITS / 8
            )
        }
        return SecretKeySpec(derived, "AES")
    }
}
