package com.example.payment.piprapay

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

sealed class CloudIdempotencyOutcome {
    data object Recorded : CloudIdempotencyOutcome()
    data object AlreadyCredited : CloudIdempotencyOutcome()
    data object SkippedOfflineOrSignedOut : CloudIdempotencyOutcome()
}

/**
 * Global Admin-controlled PipraPay gateway configuration (`app_config/payment_settings`),
 * cloud idempotency ledger (`users/{uid}/piprapay_deposits/{ppId}`), and persistent pending
 * checkout session store for interrupted-payment recovery.
 */
class PipraPayConfigRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun firebaseAuthOrNull(): FirebaseAuth? = runCatching {
        FirebaseAuth.getInstance()
    }.getOrNull()

    private fun isFirebaseAuthenticated(): Boolean = firebaseAuthOrNull()?.currentUser != null

    private fun firestoreOrNull(): FirebaseFirestore? = runCatching {
        val dbId = context.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    }.getOrNull()

    fun loadLocalFallbackConfig(): PipraPayGlobalConfig {
        val hasSaved = prefs.contains(KEY_AUTO_ENABLED)
        if (!hasSaved) {
            return PipraPayGlobalConfig(source = PipraPayConfigSource.DEFAULT_FALLBACK)
        }
        val rawUrl = prefs.getString(KEY_BASE_URL, PipraPayDefaults.DEFAULT_BASE_URL).orEmpty()
        val validUrl = PipraPayApiClient.normalizeAndValidateBaseUrl(rawUrl)
            .getOrDefault(PipraPayDefaults.DEFAULT_BASE_URL)
        return PipraPayGlobalConfig(
            autoDepositEnabled = prefs.getBoolean(KEY_AUTO_ENABLED, true),
            baseUrl = validUrl,
            currency = prefs.getString(KEY_CURRENCY, PipraPayDefaults.DEFAULT_CURRENCY).orEmpty()
                .ifBlank { PipraPayDefaults.DEFAULT_CURRENCY },
            updatedByEmail = prefs.getString(KEY_UPDATED_BY_EMAIL, "").orEmpty(),
            updatedByUid = prefs.getString(KEY_UPDATED_BY_UID, "").orEmpty(),
            updatedAtMillis = prefs.getLong(KEY_UPDATED_AT, 0L),
            source = PipraPayConfigSource.LOCAL_CACHE_FALLBACK
        )
    }

    private fun saveLocalFallbackConfig(config: PipraPayGlobalConfig) {
        prefs.edit()
            .putBoolean(KEY_AUTO_ENABLED, config.autoDepositEnabled)
            .putString(KEY_BASE_URL, config.baseUrl)
            .putString(KEY_CURRENCY, config.currency)
            .putString(KEY_UPDATED_BY_EMAIL, config.updatedByEmail)
            .putString(KEY_UPDATED_BY_UID, config.updatedByUid)
            .putLong(KEY_UPDATED_AT, config.updatedAtMillis)
            .apply()
    }

    /**
     * Real-time Firestore listener so toggling Auto vs Manual in the Admin Panel updates
     * signed-in FynPlay Pro user devices instantly without unauthenticated launch errors.
     */
    fun observeGlobalConfig(): Flow<PipraPayGlobalConfig> = callbackFlow {
        trySend(loadLocalFallbackConfig())

        val db = firestoreOrNull()
        val auth = firebaseAuthOrNull()
        if (db == null || auth == null) {
            close()
            return@callbackFlow
        }

        var snapshotRegistration: com.google.firebase.firestore.ListenerRegistration? = null
        var listeningUid: String? = null

        fun detachSnapshot() {
            snapshotRegistration?.remove()
            snapshotRegistration = null
            listeningUid = null
        }

        fun attachSnapshotIfSignedIn(uid: String?) {
            if (uid == null) {
                detachSnapshot()
                return
            }
            if (listeningUid == uid && snapshotRegistration != null) return
            detachSnapshot()
            listeningUid = uid
            snapshotRegistration = db.collection(COL_APP_CONFIG)
                .document(DOC_PAYMENT_SETTINGS)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.d(TAG, "observeGlobalConfig notice: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap != null && snap.exists()) {
                        val parsed = parseDocument(snap)
                        saveLocalFallbackConfig(parsed)
                        trySend(parsed)
                    } else {
                        trySend(loadLocalFallbackConfig())
                    }
                }
        }

        val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            attachSnapshotIfSignedIn(firebaseAuth.currentUser?.uid)
        }
        auth.addAuthStateListener(authListener)
        attachSnapshotIfSignedIn(auth.currentUser?.uid)

        awaitClose {
            auth.removeAuthStateListener(authListener)
            detachSnapshot()
        }
    }

    suspend fun fetchLatestGlobalConfig(forceServer: Boolean = true): PipraPayGlobalConfig {
        if (!isFirebaseAuthenticated()) {
            return loadLocalFallbackConfig()
        }
        val db = firestoreOrNull() ?: return loadLocalFallbackConfig()
        val ref = db.collection(COL_APP_CONFIG).document(DOC_PAYMENT_SETTINGS)
        val snap = runCatching {
            if (forceServer) ref.get(Source.SERVER).await() else ref.get().await()
        }.getOrNull()

        if (snap != null && snap.exists()) {
            val parsed = parseDocument(snap)
            saveLocalFallbackConfig(parsed)
            return parsed
        }
        return loadLocalFallbackConfig()
    }

    /**
     * Saves the Admin's Auto/Manual deposit toggle and PipraPay Base URL globally to Firestore
     * AND updates local mirror cache immediately.
     */
    suspend fun saveGlobalConfig(
        autoDepositEnabled: Boolean,
        rawBaseUrl: String,
        currency: String = PipraPayDefaults.DEFAULT_CURRENCY
    ): Result<PipraPayGlobalConfig> = runCatching {
        val cleanBaseUrl = PipraPayApiClient.normalizeAndValidateBaseUrl(rawBaseUrl).getOrThrow()
        val cleanCurrency = currency.trim().uppercase().ifBlank { PipraPayDefaults.DEFAULT_CURRENCY }.take(8)

        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException(
                "Sign in with your authorized Admin Google account first to publish global PipraPay settings to all devices."
            )
        val db = firestoreOrNull()
            ?: throw IllegalStateException("Cloud database is not initialized.")

        val docRef = db.collection(COL_APP_CONFIG).document(DOC_PAYMENT_SETTINGS)
        val existingSnap = runCatching { docRef.get(Source.SERVER).await() }.getOrNull()
        val createdAtVal: Any = existingSnap?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
        val adminEmail = user.email?.trim().orEmpty().ifBlank { "admin@fynplay.local" }

        val payload = hashMapOf<String, Any>(
            "autoDepositEnabled" to autoDepositEnabled,
            "pipraPayBaseUrl" to cleanBaseUrl,
            "currency" to cleanCurrency,
            "updatedByEmail" to adminEmail,
            "updatedByUid" to user.uid,
            "createdAt" to createdAtVal,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        try {
            docRef.set(payload).await()
        } catch (e: Exception) {
            val ffe = e as? FirebaseFirestoreException
            val msg = when (ffe?.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Access denied: Sign in with an authorized Admin Google account (and ensure firestore.rules are deployed)."
                else -> e.localizedMessage ?: "Failed to save global PipraPay settings."
            }
            throw IllegalStateException(msg, e)
        }

        val saved = PipraPayGlobalConfig(
            autoDepositEnabled = autoDepositEnabled,
            baseUrl = cleanBaseUrl,
            currency = cleanCurrency,
            updatedByEmail = adminEmail,
            updatedByUid = user.uid,
            updatedAtMillis = System.currentTimeMillis(),
            source = PipraPayConfigSource.CLOUD_LIVE
        )
        saveLocalFallbackConfig(saved)
        saved
    }

    /**
     * Secondary cloud idempotency lock (`users/{uid}/piprapay_deposits/{safePpId}`).
     * Uses Firestore `runTransaction` so even across two devices logged into the same account,
     * the same `pp_id` can NEVER be credited twice!
     */
    suspend fun acquireCloudIdempotencyLock(
        ppId: String,
        orderId: String,
        verifiedAmount: Double,
        paymentMethod: String,
        gatewayTrxId: String
    ): CloudIdempotencyOutcome {
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
            ?: return CloudIdempotencyOutcome.SkippedOfflineOrSignedOut
        val db = firestoreOrNull() ?: return CloudIdempotencyOutcome.SkippedOfflineOrSignedOut
        val safeDocId = sanitizeDocId(ppId)
        val docRef = db.collection("users")
            .document(user.uid)
            .collection(SUBCOL_PIPRAPAY_DEPOSITS)
            .document(safeDocId)

        return runCatching {
            val alreadyExists = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                if (snap.exists()) {
                    true
                } else {
                    tx.set(
                        docRef,
                        hashMapOf(
                            "userId" to user.uid,
                            "ppId" to ppId.trim().take(120),
                            "orderId" to orderId.trim().take(120),
                            "amount" to verifiedAmount,
                            "paymentMethod" to paymentMethod.trim().take(60),
                            "transactionId" to gatewayTrxId.trim().take(120),
                            "status" to "CREDITED",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    false
                }
            }.await()

            if (alreadyExists) CloudIdempotencyOutcome.AlreadyCredited else CloudIdempotencyOutcome.Recorded
        }.getOrElse { err ->
            Log.d(TAG, "Cloud idempotency lock fallback (local Room lock still enforced): ${err.message}")
            CloudIdempotencyOutcome.SkippedOfflineOrSignedOut
        }
    }

    // ---- Pending Checkout Session Persistence (Recovery for interrupted payments) ----

    fun savePendingSession(session: PendingPipraPaySession) {
        prefs.edit()
            .putString(KEY_PENDING_PP_ID, session.ppId)
            .putString(KEY_PENDING_ORDER_ID, session.orderId)
            .putString(KEY_PENDING_CHECKOUT_URL, session.checkoutUrl)
            .putString(KEY_PENDING_AMOUNT, session.requestedAmount.toString())
            .putLong(KEY_PENDING_LOCAL_UID, session.localUserId)
            .putString(KEY_PENDING_BASE_URL, session.baseUrl)
            .putLong(KEY_PENDING_CREATED_AT, session.createdAtMillis)
            .putString(KEY_PENDING_METHOD, session.selectedMethod)
            .apply()
    }

    fun loadPendingSession(forLocalUserId: Long? = null): PendingPipraPaySession? {
        val ppId = prefs.getString(KEY_PENDING_PP_ID, null)?.trim()
        if (ppId.isNullOrEmpty()) return null
        val uid = prefs.getLong(KEY_PENDING_LOCAL_UID, -1L)
        if (forLocalUserId != null && uid > 0L && uid != forLocalUserId) return null
        val createdAt = prefs.getLong(KEY_PENDING_CREATED_AT, 0L)
        // Expire abandoned local pending reminders after 48 hours
        if (createdAt > 0L && System.currentTimeMillis() - createdAt > 48L * 60L * 60L * 1000L) {
            clearPendingSession()
            return null
        }
        return PendingPipraPaySession(
            ppId = ppId,
            orderId = prefs.getString(KEY_PENDING_ORDER_ID, "").orEmpty(),
            checkoutUrl = prefs.getString(KEY_PENDING_CHECKOUT_URL, "").orEmpty(),
            requestedAmount = prefs.getString(KEY_PENDING_AMOUNT, "0")?.toDoubleOrNull() ?: 0.0,
            localUserId = uid,
            baseUrl = prefs.getString(KEY_PENDING_BASE_URL, PipraPayDefaults.DEFAULT_BASE_URL).orEmpty()
                .ifBlank { PipraPayDefaults.DEFAULT_BASE_URL },
            createdAtMillis = createdAt,
            selectedMethod = prefs.getString(KEY_PENDING_METHOD, "").orEmpty()
        )
    }

    fun clearPendingSession() {
        prefs.edit()
            .remove(KEY_PENDING_PP_ID)
            .remove(KEY_PENDING_ORDER_ID)
            .remove(KEY_PENDING_CHECKOUT_URL)
            .remove(KEY_PENDING_AMOUNT)
            .remove(KEY_PENDING_LOCAL_UID)
            .remove(KEY_PENDING_BASE_URL)
            .remove(KEY_PENDING_CREATED_AT)
            .remove(KEY_PENDING_METHOD)
            .apply()
    }

    private fun parseDocument(snap: DocumentSnapshot): PipraPayGlobalConfig {
        val rawUrl = snap.getString("pipraPayBaseUrl").orEmpty()
        val cleanUrl = PipraPayApiClient.normalizeAndValidateBaseUrl(rawUrl)
            .getOrDefault(PipraPayDefaults.DEFAULT_BASE_URL)
        return PipraPayGlobalConfig(
            autoDepositEnabled = snap.getBoolean("autoDepositEnabled") ?: true,
            baseUrl = cleanUrl,
            currency = snap.getString("currency")?.trim().orEmpty().ifBlank { PipraPayDefaults.DEFAULT_CURRENCY },
            updatedByEmail = snap.getString("updatedByEmail").orEmpty(),
            updatedByUid = snap.getString("updatedByUid").orEmpty(),
            updatedAtMillis = snap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L,
            source = PipraPayConfigSource.CLOUD_LIVE
        )
    }

    private fun sanitizeDocId(raw: String): String {
        val clean = raw.trim().replace(Regex("[^A-Za-z0-9_.-]"), "_").take(100)
        return clean.ifBlank { "pp_${System.currentTimeMillis()}" }
    }

    companion object {
        private const val TAG = "PipraPayConfigRepo"
        private const val PREFS_NAME = "fynplay_piprapay_store"
        const val COL_APP_CONFIG = "app_config"
        const val DOC_PAYMENT_SETTINGS = "payment_settings"
        const val SUBCOL_PIPRAPAY_DEPOSITS = "piprapay_deposits"

        private const val KEY_AUTO_ENABLED = "pp_auto_enabled"
        private const val KEY_BASE_URL = "pp_base_url"
        private const val KEY_CURRENCY = "pp_currency"
        private const val KEY_UPDATED_BY_EMAIL = "pp_updated_by_email"
        private const val KEY_UPDATED_BY_UID = "pp_updated_by_uid"
        private const val KEY_UPDATED_AT = "pp_updated_at"

        private const val KEY_PENDING_PP_ID = "pending_pp_id"
        private const val KEY_PENDING_ORDER_ID = "pending_order_id"
        private const val KEY_PENDING_CHECKOUT_URL = "pending_checkout_url"
        private const val KEY_PENDING_AMOUNT = "pending_amount"
        private const val KEY_PENDING_LOCAL_UID = "pending_local_uid"
        private const val KEY_PENDING_BASE_URL = "pending_base_url"
        private const val KEY_PENDING_CREATED_AT = "pending_created_at"
        private const val KEY_PENDING_METHOD = "pending_method"
    }
}
