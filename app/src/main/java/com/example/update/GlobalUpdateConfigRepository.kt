package com.example.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Central backend repository for Global Admin Update URL Configuration.
 *
 * Architecture:
 * - Document path: `app_config/update_settings` (named Firestore DB via `R.string.firestore_database_id`)
 * - Audit log path: `app_config/update_settings/history/{entryId}`
 * - Read path: Every client fetches directly from `Source.SERVER` on launch so admin URL changes
 *   propagate globally without an app reinstall or stale local URL lock-in. Local cache is used
 *   strictly as a fallback if the config server is temporarily unreachable.
 * - Write path: Strictly protected by verified Admin Google Firebase Authentication + Firestore
 *   Security Rules enforcing HTTPS URL format and immutable audit trail creation.
 */
class GlobalUpdateConfigRepository(private val context: Context) {

    private val stateStore = UpdateStateStore(context)

    private fun firestoreOrNull(): FirebaseFirestore? = runCatching {
        val dbId = context.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    }.getOrNull()

    private fun firebaseAuthOrNull(): FirebaseAuth? = runCatching {
        FirebaseAuth.getInstance()
    }.getOrNull()

    fun currentAdminEmail(): String? = firebaseAuthOrNull()?.currentUser?.email

    fun isFirebaseAuthenticated(): Boolean = firebaseAuthOrNull()?.currentUser != null

    private fun isNetworkAvailable(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    /**
     * Queries the central Firestore backend first (`Source.SERVER`) when authenticated so updated
     * Admin URLs reach signed-in devices immediately. Falls back cleanly to last-valid cached
     * config or defaults when signed out, offline, or temporarily unreachable.
     */
    suspend fun fetchLatestGlobalConfig(forceServer: Boolean = true): GlobalUpdateConfig {
        if (!isFirebaseAuthenticated()) {
            return stateStore.loadFallbackGlobalConfig()
        }
        val db = firestoreOrNull() ?: return stateStore.loadFallbackGlobalConfig()
        val docRef = db.collection(COL_APP_CONFIG).document(DOC_UPDATE_SETTINGS)
        val useServer = forceServer && isNetworkAvailable()

        val snap = runCatching {
            if (useServer) {
                docRef.get(Source.SERVER).await()
            } else {
                docRef.get(Source.CACHE).await()
            }
        }.onFailure { err ->
            Log.d(TAG, "Global update config cache fallback active: ${err.message}")
        }.getOrNull()

        if (snap != null && snap.exists()) {
            val parsed = parseConfigDocument(snap)
            if (parsed != null) {
                stateStore.saveFallbackGlobalConfig(parsed)
                return parsed
            }
        } else if (snap != null && !snap.exists()) {
            // Document hasn't been customized by an admin yet — return clean defaults
            return GlobalUpdateConfig(source = UpdateConfigSource.DEFAULT_FALLBACK)
        }

        return stateStore.loadFallbackGlobalConfig()
    }

    /**
     * Real-time observer for Admin Panel Update Settings so live changes reflect once signed in,
     * without triggering unauthenticated Firestore PERMISSION_DENIED errors on cold launch.
     */
    fun observeGlobalConfig(): Flow<GlobalUpdateConfig> = callbackFlow {
        val fallback = stateStore.loadFallbackGlobalConfig()
        trySend(fallback)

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
                .document(DOC_UPDATE_SETTINGS)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.d(TAG, "observeGlobalConfig listener notice: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap != null && snap.exists()) {
                        val parsed = parseConfigDocument(snap)
                        if (parsed != null) {
                            stateStore.saveFallbackGlobalConfig(parsed)
                            trySend(parsed)
                        }
                    } else {
                        trySend(GlobalUpdateConfig(source = UpdateConfigSource.DEFAULT_FALLBACK))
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

    /**
     * Admin-only real-time observer of update URL configuration change history.
     */
    fun observeConfigHistory(): Flow<List<UpdateConfigHistoryEntry>> = callbackFlow {
        val db = firestoreOrNull()
        if (db == null || !isFirebaseAuthenticated()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        val registration = db.collection(COL_APP_CONFIG)
            .document(DOC_UPDATE_SETTINGS)
            .collection(SUBCOL_HISTORY)
            .orderBy("changedAt", Query.Direction.DESCENDING)
            .limit(25)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.d(TAG, "observeConfigHistory listener notice: ${err.message}")
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { doc ->
                    runCatching {
                        UpdateConfigHistoryEntry(
                            id = doc.id,
                            apkDownloadUrl = doc.getString("apkDownloadUrl").orEmpty(),
                            versionCheckUrl = doc.getString("versionCheckUrl").orEmpty(),
                            previousApkDownloadUrl = doc.getString("previousApkDownloadUrl").orEmpty(),
                            previousVersionCheckUrl = doc.getString("previousVersionCheckUrl").orEmpty(),
                            adminEmail = doc.getString("adminEmail").orEmpty(),
                            adminUid = doc.getString("adminUid").orEmpty(),
                            changedAtMillis = doc.getTimestamp("changedAt")?.toDate()?.time ?: 0L
                        )
                    }.getOrNull()
                }.orEmpty()
                trySend(list)
            }

        awaitClose { registration.remove() }
    }

    /**
     * Validates both URLs strictly and saves them centrally to Firestore along with an
     * immutable audit trail record containing admin identity and server timestamp.
     */
    suspend fun saveGlobalConfig(
        apkDownloadUrl: String,
        versionCheckUrl: String
    ): Result<GlobalUpdateConfig> = runCatching {
        val apkCheck = UpdateUrlValidator.validateHttpsUrl(apkDownloadUrl, "APK Download URL")
        require(apkCheck.isValid) { apkCheck.errorMessage ?: "Invalid APK Download URL." }

        val versionCheck = UpdateUrlValidator.validateHttpsUrl(versionCheckUrl, "Version Check URL")
        require(versionCheck.isValid) { versionCheck.errorMessage ?: "Invalid Version Check URL." }

        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException(
                "Sign in with your authorized Admin Google account first to publish global update URLs."
            )

        val db = firestoreOrNull()
            ?: throw IllegalStateException("Cloud database is not initialized.")

        val docRef = db.collection(COL_APP_CONFIG).document(DOC_UPDATE_SETTINGS)
        val existingSnap = runCatching { docRef.get(Source.SERVER).await() }.getOrNull()
        val prevConfig = existingSnap?.takeIf { it.exists() }?.let { parseConfigDocument(it) }
        val prevCreatedAt: Any = existingSnap?.getTimestamp("createdAt") ?: FieldValue.serverTimestamp()
        val nextVersion = (prevConfig?.configVersion ?: 0L) + 1L

        val adminEmail = user.email?.trim().orEmpty().ifBlank { "admin@fynplay.local" }
        val adminUid = user.uid

        val configPayload = hashMapOf<String, Any>(
            "apkDownloadUrl" to apkCheck.normalizedUrl,
            "versionCheckUrl" to versionCheck.normalizedUrl,
            "updatedByEmail" to adminEmail,
            "updatedByUid" to adminUid,
            "configVersion" to nextVersion,
            "createdAt" to prevCreatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val historyId = "chg_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        val historyRef = docRef.collection(SUBCOL_HISTORY).document(historyId)
        val historyPayload = hashMapOf<String, Any>(
            "apkDownloadUrl" to apkCheck.normalizedUrl,
            "versionCheckUrl" to versionCheck.normalizedUrl,
            "previousApkDownloadUrl" to (prevConfig?.apkDownloadUrl ?: AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL),
            "previousVersionCheckUrl" to (prevConfig?.versionCheckUrl ?: AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL),
            "adminEmail" to adminEmail,
            "adminUid" to adminUid,
            "configVersion" to nextVersion,
            "changedAt" to FieldValue.serverTimestamp()
        )

        try {
            val batch = db.batch()
            batch.set(docRef, configPayload)
            batch.set(historyRef, historyPayload)
            batch.commit().await()
        } catch (e: Exception) {
            throw IllegalStateException(formatFirestoreError(e), e)
        }

        val saved = GlobalUpdateConfig(
            apkDownloadUrl = apkCheck.normalizedUrl,
            versionCheckUrl = versionCheck.normalizedUrl,
            updatedByEmail = adminEmail,
            updatedByUid = adminUid,
            updatedAtMillis = System.currentTimeMillis(),
            configVersion = nextVersion,
            source = UpdateConfigSource.CLOUD_LIVE
        )
        stateStore.saveFallbackGlobalConfig(saved)
        saved
    }

    private fun parseConfigDocument(snap: DocumentSnapshot): GlobalUpdateConfig? {
        val rawApk = snap.getString("apkDownloadUrl").orEmpty()
        val rawVer = snap.getString("versionCheckUrl").orEmpty()
        val apkValid = UpdateUrlValidator.validateHttpsUrl(rawApk)
        val verValid = UpdateUrlValidator.validateHttpsUrl(rawVer)
        val resolvedApk = if (apkValid.isValid) apkValid.normalizedUrl else AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL
        val resolvedVer = if (verValid.isValid) verValid.normalizedUrl else AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL

        val ts: Timestamp? = snap.getTimestamp("updatedAt")
        return GlobalUpdateConfig(
            apkDownloadUrl = resolvedApk,
            versionCheckUrl = resolvedVer,
            updatedByEmail = snap.getString("updatedByEmail").orEmpty(),
            updatedByUid = snap.getString("updatedByUid").orEmpty(),
            updatedAtMillis = ts?.toDate()?.time ?: 0L,
            configVersion = snap.getLong("configVersion") ?: 1L,
            source = UpdateConfigSource.CLOUD_LIVE
        )
    }

    private fun formatFirestoreError(err: Exception): String {
        val ffe = err as? FirebaseFirestoreException
        return when (ffe?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Access denied: Your signed-in Google account is not authorized as an Admin in cloud security rules."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Cloud config server is temporarily unavailable. Check your internet connection and retry."
            else -> err.localizedMessage ?: "Failed to save global update configuration."
        }
    }

    companion object {
        private const val TAG = "GlobalUpdateConfigRepo"
        const val COL_APP_CONFIG = "app_config"
        const val DOC_UPDATE_SETTINGS = "update_settings"
        const val SUBCOL_HISTORY = "history"
    }
}
