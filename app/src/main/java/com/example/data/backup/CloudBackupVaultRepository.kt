package com.example.data.backup

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class OperationType {
    CREATE, UPDATE, DELETE, LIST, GET, WRITE
}

data class CloudVaultRecord(
    val docId: String = "latest",
    val userId: String,
    val email: String,
    val payloadJson: String,
    val exportedAt: Long,
    val accountCount: Int,
    val transactionCount: Int,
    val updatedAtMillis: Long
)

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?
) {
    val auth = runCatching { Firebase.auth }.getOrNull()
    val currentUser = auth?.currentUser

    val providerInfo = JSONArray()
    currentUser?.providerData?.forEach { profile ->
        val providerObj = JSONObject().apply {
            put("providerId", profile.providerId)
            put("displayName", profile.displayName)
            put("email", profile.email)
            put("photoUrl", profile.photoUrl?.toString())
        }
        providerInfo.put(providerObj)
    }

    val authInfo = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("isAnonymous", currentUser?.isAnonymous)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", providerInfo)
    }

    val errInfo = JSONObject().apply {
        put("error", error.message ?: error.toString())
        put("operationType", operationType.name.lowercase())
        put("path", path)
        put("authInfo", authInfo)
    }

    val jsonString = errInfo.toString()
    Log.e("FirestoreError", jsonString, error)
}

class CloudBackupVaultRepository(
    private val context: Context,
    private val firestoreProvider: () -> FirebaseFirestore = {
        val dbId = context.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    }
) {

    companion object {
        private const val BACKUP_DOC_ID = "latest"
        private const val VERSIONED_DOC_PREFIX = "bk_"
        private const val MAX_PAYLOAD_CHARS = 940_000
        const val VAULT_FILE_ID_PREFIX = "vault:"

        fun formatIso8601(millis: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return fmt.format(Date(millis))
        }

        fun buildVersionedDocId(timestampMillis: Long = System.currentTimeMillis()): String {
            val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            return "$VERSIONED_DOC_PREFIX${fmt.format(Date(timestampMillis))}"
        }
    }

    fun currentFirebaseUid(): String? = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()

    fun currentFirebaseEmail(): String? = runCatching { Firebase.auth.currentUser?.email }.getOrNull()

    suspend fun uploadSnapshotToVault(
        payloadJson: String,
        snapshot: FullBackupSnapshot,
        fallbackEmail: String? = null,
        explicitUid: String? = null,
        saveVersionedCopy: Boolean = true,
        retentionCount: Int = 10
    ): Result<CloudVaultRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = explicitUid ?: currentFirebaseUid()
                ?: throw IllegalStateException("Firebase Auth session not signed in")
            val rawEmail = (currentFirebaseEmail() ?: fallbackEmail ?: "").trim()
            val email = if (rawEmail.contains("@")) rawEmail else "user@gmail.com"
            if (payloadJson.length > MAX_PAYLOAD_CHARS) {
                throw IllegalArgumentException("Backup payload exceeds Firestore document limit")
            }

            val db = firestoreProvider()
            val backupsCol = db.collection("users").document(uid).collection("backups")
            val latestPath = "users/$uid/backups/$BACKUP_DOC_ID"
            val latestRef = backupsCol.document(BACKUP_DOC_ID)

            val existing = try {
                latestRef.get().await()
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.GET, latestPath)
                null
            }

            val nowMillis = System.currentTimeMillis()
            val createdValue: Any = existing?.getTimestamp("createdAt")
                ?: com.google.firebase.firestore.FieldValue.serverTimestamp()
            val updatedValue: Any = com.google.firebase.firestore.FieldValue.serverTimestamp()

            val data = mapOf(
                "userId" to uid,
                "email" to email,
                "payloadJson" to payloadJson,
                "exportedAt" to snapshot.exportedAt,
                "accountCount" to snapshot.accounts.size,
                "transactionCount" to snapshot.transactions.size,
                "schemaVersion" to snapshot.schemaVersion.coerceIn(1, 100),
                "createdAt" to createdValue,
                "updatedAt" to updatedValue
            )

            try {
                if (existing != null && existing.exists()) {
                    latestRef.set(data, SetOptions.merge()).await()
                } else {
                    latestRef.set(data).await()
                }
            } catch (e: Exception) {
                handleFirestoreError(
                    e,
                    if (existing != null && existing.exists()) OperationType.UPDATE else OperationType.CREATE,
                    latestPath
                )
                throw e
            }

            var activeDocId = BACKUP_DOC_ID
            if (saveVersionedCopy) {
                val versionDocId = buildVersionedDocId(snapshot.exportedAt.takeIf { it > 0L } ?: nowMillis)
                val versionPath = "users/$uid/backups/$versionDocId"
                val versionData = mapOf(
                    "userId" to uid,
                    "email" to email,
                    "payloadJson" to payloadJson,
                    "exportedAt" to snapshot.exportedAt,
                    "accountCount" to snapshot.accounts.size,
                    "transactionCount" to snapshot.transactions.size,
                    "schemaVersion" to snapshot.schemaVersion.coerceIn(1, 100),
                    "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )
                runCatching {
                    backupsCol.document(versionDocId).set(versionData).await()
                    activeDocId = versionDocId
                    pruneOldVaultBackups(uid, retentionCount.coerceIn(1, 30), versionDocId)
                }.onFailure { err ->
                    handleFirestoreError(err as? Exception ?: Exception(err), OperationType.CREATE, versionPath)
                }
            }

            CloudVaultRecord(
                docId = activeDocId,
                userId = uid,
                email = email,
                payloadJson = payloadJson,
                exportedAt = snapshot.exportedAt,
                accountCount = snapshot.accounts.size,
                transactionCount = snapshot.transactions.size,
                updatedAtMillis = nowMillis
            )
        }
    }

    private suspend fun pruneOldVaultBackups(uid: String, keepCount: Int, protectedDocId: String) {
        val db = firestoreProvider()
        val snap = db.collection("users").document(uid).collection("backups").get().await()
        val versionedDocs = snap.documents
            .filter { it.id.startsWith(VERSIONED_DOC_PREFIX) }
            .sortedByDescending { it.getLong("exportedAt") ?: 0L }
        if (versionedDocs.size <= keepCount) return
        versionedDocs.drop(keepCount).forEach { doc ->
            if (doc.id != protectedDocId) {
                runCatching { doc.reference.delete().await() }
            }
        }
    }

    suspend fun listVaultBackups(
        explicitUid: String? = null
    ): Result<List<DriveBackupHistoryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = explicitUid ?: currentFirebaseUid()
                ?: throw IllegalStateException("Firebase Auth session not signed in")
            val db = firestoreProvider()
            val path = "users/$uid/backups"
            val snap = try {
                db.collection("users").document(uid).collection("backups")
                    .orderBy("exportedAt", Query.Direction.DESCENDING)
                    .limit(30)
                    .get()
                    .await()
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, path)
                throw e
            }

            val items = mutableListOf<DriveBackupHistoryItem>()
            snap.documents.forEach { doc ->
                val payload = doc.getString("payloadJson") ?: return@forEach
                val exportedAt = doc.getLong("exportedAt")
                    ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                    ?: System.currentTimeMillis()
                val encrypted = BackupArchiveCodec.inspectManifest(payload).getOrNull()?.encrypted == true
                val fileName = if (doc.id == BACKUP_DOC_ID) {
                    "FynPlayPro_CloudVault_Latest.fpb"
                } else {
                    "FynPlayPro_Backup_${doc.id.removePrefix(VERSIONED_DOC_PREFIX)}.fpb"
                }
                items += DriveBackupHistoryItem(
                    fileId = "$VAULT_FILE_ID_PREFIX${doc.id}",
                    fileName = fileName,
                    modifiedTimeIso = formatIso8601(exportedAt),
                    modifiedAtMillis = exportedAt,
                    sizeBytes = payload.toByteArray(Charsets.UTF_8).size.toLong(),
                    folderName = "Google Cloud Drive Vault",
                    encrypted = encrypted,
                    isLegacy = !BackupArchiveCodec.isV2Archive(payload)
                )
            }
            // Prefer versioned entries if available; otherwise include 'latest'
            val versioned = items.filter { it.fileId != "${VAULT_FILE_ID_PREFIX}$BACKUP_DOC_ID" }
            if (versioned.isNotEmpty()) versioned.sortedByDescending { it.modifiedAtMillis }
            else items.sortedByDescending { it.modifiedAtMillis }
        }
    }

    suspend fun downloadVaultRecordByDocId(
        docId: String,
        explicitUid: String? = null
    ): Result<CloudVaultRecord?> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = explicitUid ?: currentFirebaseUid()
                ?: throw IllegalStateException("Firebase Auth session not signed in")
            val cleanDocId = docId.removePrefix(VAULT_FILE_ID_PREFIX).ifBlank { BACKUP_DOC_ID }
            val db = firestoreProvider()
            val path = "users/$uid/backups/$cleanDocId"
            val docRef = db.collection("users").document(uid).collection("backups").document(cleanDocId)

            val snap = try {
                docRef.get().await()
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.GET, path)
                throw e
            }

            if (!snap.exists()) return@runCatching null
            val payload = snap.getString("payloadJson") ?: return@runCatching null
            val email = snap.getString("email") ?: currentFirebaseEmail().orEmpty()
            val exportedAt = snap.getLong("exportedAt") ?: System.currentTimeMillis()
            val accountCount = (snap.getLong("accountCount") ?: 0L).toInt()
            val txCount = (snap.getLong("transactionCount") ?: 0L).toInt()
            val updatedAtMillis = snap.getTimestamp("updatedAt")?.toDate()?.time ?: exportedAt

            CloudVaultRecord(
                docId = cleanDocId,
                userId = uid,
                email = email,
                payloadJson = payload,
                exportedAt = exportedAt,
                accountCount = accountCount,
                transactionCount = txCount,
                updatedAtMillis = updatedAtMillis
            )
        }
    }

    suspend fun deleteVaultRecordByDocId(
        docId: String,
        explicitUid: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = explicitUid ?: currentFirebaseUid()
                ?: throw IllegalStateException("Firebase Auth session not signed in")
            val cleanDocId = docId.removePrefix(VAULT_FILE_ID_PREFIX).ifBlank { return@runCatching }
            val db = firestoreProvider()
            val path = "users/$uid/backups/$cleanDocId"
            try {
                db.collection("users").document(uid).collection("backups").document(cleanDocId).delete().await()
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, path)
                throw e
            }
        }
    }

    suspend fun downloadLatestVaultRecord(
        explicitUid: String? = null
    ): Result<CloudVaultRecord?> = downloadVaultRecordByDocId(BACKUP_DOC_ID, explicitUid)
}
