package com.example.data.backup

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.min

sealed class GoogleAccountSignInOutcome {
    data class Success(
        val email: String,
        val displayName: String?,
        val firebaseUid: String? = null
    ) : GoogleAccountSignInOutcome()
    data object Cancelled : GoogleAccountSignInOutcome()
    data class NoAccount(val message: String) : GoogleAccountSignInOutcome()
    data class Error(val message: String) : GoogleAccountSignInOutcome()
}

sealed class DriveAuthState {
    data class Authorized(val accessToken: String, val email: String?) : DriveAuthState()
    data class NeedsConsent(val pendingIntent: PendingIntent, val email: String?) : DriveAuthState()
    data class Error(val message: String) : DriveAuthState()
}

sealed class DriveSyncResult {
    data class Success(
        val email: String?,
        val timestamp: Long,
        val fileId: String,
        val channelLabel: String = "Google Drive",
        val fileName: String = "",
        val sizeBytes: Long = 0L,
        val prunedCount: Int = 0
    ) : DriveSyncResult()
    data class NeedsConsent(val pendingIntent: PendingIntent, val email: String?) : DriveSyncResult()
    data class Error(val message: String) : DriveSyncResult()
}

sealed class DriveRestoreResult {
    data class Success(
        val jsonPayload: String,
        val email: String?,
        val modifiedTime: String?,
        val fileId: String,
        val channelLabel: String = "Google Drive",
        val fileName: String = ""
    ) : DriveRestoreResult()
    data class NeedsConsent(val pendingIntent: PendingIntent, val email: String?) : DriveRestoreResult()
    data class NotFound(val email: String?) : DriveRestoreResult()
    data class Error(val message: String) : DriveRestoreResult()
}

sealed class DriveHistoryResult {
    data class Success(
        val items: List<DriveBackupHistoryItem>,
        val email: String?
    ) : DriveHistoryResult()
    data class NeedsConsent(val pendingIntent: PendingIntent, val email: String?) : DriveHistoryResult()
    data class Error(val message: String) : DriveHistoryResult()
}

sealed class DriveDeleteResult {
    data object Success : DriveDeleteResult()
    data class NeedsConsent(val pendingIntent: PendingIntent, val email: String?) : DriveDeleteResult()
    data class Error(val message: String) : DriveDeleteResult()
}

/**
 * Streams a [ByteArray] through OkHttp in 8KB chunks while emitting real, accurate
 * byte-level upload progress (bytesSent, totalBytes, percent).
 */
class ProgressRequestBody(
    private val content: ByteArray,
    private val mediaType: MediaType,
    private val chunkSize: Int = 8192,
    private val onProgress: (bytesWritten: Long, totalBytes: Long, percent: Int) -> Unit
) : RequestBody() {

    override fun contentType(): MediaType = mediaType

    override fun contentLength(): Long = content.size.toLong()

    override fun writeTo(sink: BufferedSink) {
        val total = content.size.toLong().coerceAtLeast(1L)
        var offset = 0
        var lastPercent = -1
        while (offset < content.size) {
            val count = min(chunkSize, content.size - offset)
            sink.write(content, offset, count)
            offset += count
            val pct = ((offset.toLong() * 100L) / total).toInt().coerceIn(0, 100)
            if (pct != lastPercent || offset >= content.size) {
                lastPercent = pct
                onProgress(offset.toLong(), total, pct)
            }
        }
        if (content.isEmpty()) {
            onProgress(0L, 0L, 100)
        }
        sink.flush()
    }
}

class DriveHttpException(
    val httpCode: Int,
    val rawBody: String,
    override val message: String
) : IllegalStateException(message)

class GoogleDriveClient(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonParser = Json { ignoreUnknownKeys = true }

    private data class CachedToken(
        val token: String,
        val email: String?,
        val expiresAtMs: Long
    )

    @Volatile
    private var cachedToken: CachedToken? = null

    @Volatile
    private var cachedFolderId: Pair<String, String>? = null

    companion object {
        private const val TAG = "GoogleDriveClient"
        const val SCOPE_DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val SCOPE_EMAIL = "https://www.googleapis.com/auth/userinfo.email"

        const val BACKUP_FOLDER_NAME = "FynPlay Pro Backups"
        private const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        private const val ARCHIVE_MIME_TYPE = "application/json"

        const val APPDATA_LATEST_FILENAME = "fynplay_pro_latest.fpb"
        private const val LEGACY_FINPLAY_APPDATA_FILENAME = "finplay_pro_latest.fpb"
        private const val LEGACY_APPDATA_FILENAME = "smart_finance_pro_backup.json"
        private const val LEGACY_VISIBLE_FILENAME = "SmartFinancePro_Backup.json"
        private const val VERSIONED_PREFIX = "FynPlayPro_Backup_"
        private const val VERSIONED_EXTENSION = ".fpb"
        private const val TOKEN_CACHE_TTL_MS = 40L * 60L * 1000L

        fun buildVersionedFileName(timestampMs: Long = System.currentTimeMillis()): String {
            val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
            return "$VERSIONED_PREFIX${fmt.format(Date(timestampMs))}$VERSIONED_EXTENSION"
        }

        fun parseIso8601ToMillis(iso: String?): Long {
            if (iso.isNullOrBlank()) return 0L
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(iso)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return 0L
        }

        fun diagnoseDriveHttpError(httpCode: Int, responseBody: String): String {
            val lower = responseBody.lowercase(Locale.US)
            return when {
                httpCode == 401 ->
                    "Google Drive session expired (HTTP 401). Reconnecting or re-authorizing Google Drive is required."
                httpCode == 403 && (lower.contains("accessnotconfigured") || lower.contains("drive api has not been used") || lower.contains("has not been enabled")) ->
                    "Google Drive API is not enabled for this Google Cloud project (HTTP 403). Enable 'Google Drive API' in Google Cloud Console."
                httpCode == 403 && (lower.contains("storagequotaexceeded") || lower.contains("quota")) ->
                    "Google Drive storage quota exceeded (HTTP 403). Free up space in Google Drive and try again."
                httpCode == 403 && (lower.contains("insufficientpermissions") || lower.contains("insufficient authentication scopes")) ->
                    "Google Drive permissions are missing (HTTP 403). Tap Reconnect to grant Drive backup access."
                httpCode == 403 ->
                    "Google Drive access denied (HTTP 403). Verify OAuth consent screen & Drive permissions."
                httpCode == 404 ->
                    "Requested backup file was not found on Google Drive (HTTP 404)."
                httpCode == 429 ->
                    "Google Drive rate limit reached (HTTP 429). FynPlay Pro will retry automatically shortly."
                httpCode in 500..599 ->
                    "Google Drive service is temporarily unavailable (HTTP $httpCode). FynPlay Pro will retry automatically."
                else ->
                    "Google Drive request failed (HTTP $httpCode)."
            }
        }
    }

    fun clearTokenCache() {
        cachedToken = null
        cachedFolderId = null
    }

    fun cacheAuthorizedToken(token: String, email: String?) {
        cachedToken = CachedToken(
            token = token,
            email = email?.trim()?.takeIf { it.isNotBlank() },
            expiresAtMs = System.currentTimeMillis() + TOKEN_CACHE_TTL_MS
        )
    }

    private fun getValidCachedToken(expectedEmail: String?): CachedToken? {
        val current = cachedToken ?: return null
        if (System.currentTimeMillis() >= current.expiresAtMs) {
            cachedToken = null
            return null
        }
        val cleanExpected = expectedEmail?.trim()?.lowercase(Locale.US).orEmpty()
        val cleanCached = current.email?.trim()?.lowercase(Locale.US).orEmpty()
        if (cleanExpected.isNotBlank() && cleanCached.isNotBlank() && cleanExpected != cleanCached) {
            return null
        }
        return current
    }

    private fun resolveWebClientId(ctx: Context): String {
        val fromIdentifier = runCatching {
            val resId = ctx.resources.getIdentifier("default_web_client_id", "string", ctx.packageName)
            if (resId != 0) ctx.getString(resId) else null
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val fromR = runCatching { ctx.getString(R.string.default_web_client_id) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

        return fromIdentifier ?: fromR ?: ""
    }

    private fun generateNonce(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }

    private fun checkPlayServices(): String? {
        val availability = GoogleApiAvailability.getInstance()
        val code = availability.isGooglePlayServicesAvailable(context)
        return if (code == ConnectionResult.SUCCESS) null
        else availability.getErrorString(code)
    }

    suspend fun signInWithGoogleAccount(activity: Activity): GoogleAccountSignInOutcome {
        checkPlayServices()?.let { playErr ->
            return GoogleAccountSignInOutcome.Error("Google Play Services unavailable: $playErr")
        }
        val webClientId = resolveWebClientId(activity)
        if (webClientId.isBlank()) {
            return GoogleAccountSignInOutcome.Error("Google Sign-In is not configured (missing default_web_client_id).")
        }

        val credentialManager = CredentialManager.create(activity)
        val rawNonce = generateNonce()

        // Always send ONE credential option per GetCredentialRequest to avoid API 36 / Play Services rejection
        val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
            .setNonce(rawNonce)
            .build()

        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val response = try {
                credentialManager.getCredential(
                    context = activity,
                    request = primaryRequest
                )
            } catch (cancelErr: GetCredentialCancellationException) {
                throw cancelErr
            } catch (primaryErr: Exception) {
                val pMsg = primaryErr.message.orEmpty()
                if (pMsg.contains("cancel", ignoreCase = true) || pMsg.contains("16")) {
                    throw primaryErr
                }
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .setNonce(rawNonce)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                credentialManager.getCredential(
                    context = activity,
                    request = fallbackRequest
                )
            }
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseUser = runCatching {
                    val authCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                    Firebase.auth.signInWithCredential(authCred).await().user
                }.onFailure { err ->
                    Log.w(TAG, "Firebase Auth signInWithCredential warning", err)
                }.getOrNull()

                val resolvedEmail = firebaseUser?.email?.takeIf { it.isNotBlank() }
                    ?: googleCred.id.takeIf { it.contains("@") }
                    ?: googleCred.displayName?.takeIf { it.contains("@") }
                    ?: googleCred.id
                val resolvedName = firebaseUser?.displayName?.takeIf { it.isNotBlank() } ?: googleCred.displayName
                clearTokenCache()
                GoogleAccountSignInOutcome.Success(
                    email = resolvedEmail,
                    displayName = resolvedName,
                    firebaseUid = firebaseUser?.uid
                )
            } else {
                GoogleAccountSignInOutcome.Error("Unexpected credential type returned")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled by user", e)
            GoogleAccountSignInOutcome.Cancelled
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google accounts or credentials found on device: ${e.message}")
            GoogleAccountSignInOutcome.NoAccount(
                e.errorMessage?.toString()
                    ?: "No Google account found on this device. Please add a Google account in Android Settings."
            )
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("28433") ||
                msg.contains("matching credential", ignoreCase = true) ||
                msg.contains("No credential", ignoreCase = true) ||
                msg.contains("No matching credential", ignoreCase = true)
            ) {
                Log.w(TAG, "No matching Google credentials on device: $msg")
                return GoogleAccountSignInOutcome.NoAccount(
                    "No Google account signed in on this device yet. Add a Gmail account in Android Settings or connect via Gmail Cloud Vault."
                )
            }
            if (e is GetCredentialException && (msg.contains("cancel", ignoreCase = true) || msg.contains("16"))) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: $msg")
                return GoogleAccountSignInOutcome.Cancelled
            }
            Log.w(TAG, "Credential Manager error, checking already-signed-in Firebase/Drive session", e)
            val existingFb = runCatching { Firebase.auth.currentUser }.getOrNull()
            if (existingFb?.email?.contains("@") == true) {
                return GoogleAccountSignInOutcome.Success(
                    email = existingFb.email!!,
                    displayName = existingFb.displayName,
                    firebaseUid = existingFb.uid
                )
            }
            if (e is GetCredentialException) {
                GoogleAccountSignInOutcome.Error(
                    e.errorMessage?.toString() ?: e.localizedMessage ?: "Google Sign-In unavailable on this device."
                )
            } else {
                GoogleAccountSignInOutcome.Error(e.localizedMessage ?: "Google Sign-In unavailable on this device.")
            }
        }
    }

    suspend fun connectWithFirebaseEmail(email: String, password: String): GoogleAccountSignInOutcome =
        withContext(Dispatchers.IO) {
            val cleanEmail = email.trim()
            val cleanPass = password.trim()
            if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
                return@withContext GoogleAccountSignInOutcome.Error("Please enter a valid Gmail address.")
            }
            if (cleanPass.length < 6) {
                return@withContext GoogleAccountSignInOutcome.Error("Password must be at least 6 characters.")
            }
            runCatching {
                val auth = Firebase.auth
                val existing = auth.currentUser
                if (existing != null && existing.email.equals(cleanEmail, ignoreCase = true)) {
                    return@runCatching GoogleAccountSignInOutcome.Success(
                        email = existing.email ?: cleanEmail,
                        displayName = existing.displayName,
                        firebaseUid = existing.uid
                    )
                }
                val res = try {
                    auth.signInWithEmailAndPassword(cleanEmail, cleanPass).await()
                } catch (signInErr: Exception) {
                    val errMsg = signInErr.message.orEmpty()
                    val userMissing = signInErr is com.google.firebase.auth.FirebaseAuthInvalidUserException ||
                        errMsg.contains("USER_NOT_FOUND", ignoreCase = true) ||
                        errMsg.contains("no user record", ignoreCase = true) ||
                        errMsg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true)
                    if (userMissing) {
                        try {
                            auth.createUserWithEmailAndPassword(cleanEmail, cleanPass).await()
                        } catch (createErr: Exception) {
                            throw signInErr
                        }
                    } else {
                        throw signInErr
                    }
                }
                val user = res.user
                    ?: return@runCatching GoogleAccountSignInOutcome.Error("Authentication succeeded without a user session.")
                clearTokenCache()
                GoogleAccountSignInOutcome.Success(
                    email = user.email?.takeIf { it.isNotBlank() } ?: cleanEmail,
                    displayName = user.displayName,
                    firebaseUid = user.uid
                )
            }.getOrElse { e ->
                Log.w(TAG, "connectWithFirebaseEmail failed", e)
                GoogleAccountSignInOutcome.Error(
                    e.localizedMessage ?: "Failed to connect Gmail Cloud Vault."
                )
            }
        }

    suspend fun signOutGoogleAccount() {
        clearTokenCache()
        runCatching {
            Firebase.auth.signOut()
        }
        runCatching {
            val credentialManager = CredentialManager.create(context)
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }.onFailure { e ->
            Log.w(TAG, "Failed to clear credential state", e)
        }
    }

    suspend fun authorizeDrive(
        activity: Activity? = null,
        knownEmail: String? = null,
        forceRefresh: Boolean = false
    ): DriveAuthState = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            getValidCachedToken(knownEmail)?.let { valid ->
                return@withContext DriveAuthState.Authorized(valid.token, valid.email ?: knownEmail)
            }
        } else {
            clearTokenCache()
        }

        checkPlayServices()?.let { playErr ->
            return@withContext DriveAuthState.Error("Google Play Services unavailable: $playErr")
        }

        runCatching {
            val authClient = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context)
            }
            val cleanEmail = knownEmail?.trim()?.takeIf { it.contains("@") }
                ?: runCatching { Firebase.auth.currentUser?.email?.trim()?.takeIf { it.contains("@") } }.getOrNull()
            if (cleanEmail == null && activity == null) {
                return@withContext DriveAuthState.Error("No Google account specified for Drive authorization.")
            }
            val scopesPrimary = listOf(
                Scope(SCOPE_DRIVE_FILE),
                Scope(SCOPE_DRIVE_APPDATA),
                Scope(SCOPE_EMAIL)
            )
            val scopesFallback = listOf(
                Scope(SCOPE_DRIVE_FILE),
                Scope(SCOPE_EMAIL)
            )

            val result = runCatching {
                val b = AuthorizationRequest.builder().setRequestedScopes(scopesPrimary)
                if (cleanEmail != null) b.setAccount(Account(cleanEmail, "com.google"))
                authClient.authorize(b.build()).await()
            }.recoverCatching { primaryErr ->
                val primaryMsg = primaryErr.message.orEmpty()
                val isExpectedMissingOrCancelled = (primaryErr is ApiException && (
                    primaryErr.statusCode == CommonStatusCodes.CANCELED ||
                    primaryErr.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED ||
                    primaryMsg.contains("28433") ||
                    primaryMsg.contains("matching credential", ignoreCase = true)
                )) || primaryMsg.contains("28433") || primaryMsg.contains("matching credential", ignoreCase = true)
                if (isExpectedMissingOrCancelled) {
                    throw primaryErr
                }
                Log.w(TAG, "Primary drive.appdata scope authorization failed, falling back to drive.file scope", primaryErr)
                val b = AuthorizationRequest.builder().setRequestedScopes(scopesFallback)
                if (cleanEmail != null) b.setAccount(Account(cleanEmail, "com.google"))
                authClient.authorize(b.build()).await()
            }.getOrThrow()

            if (result.hasResolution()) {
                val pi = result.pendingIntent
                    ?: return@runCatching DriveAuthState.Error("Google Drive authorization intent unavailable")
                DriveAuthState.NeedsConsent(pi, cleanEmail ?: knownEmail)
            } else {
                val token = result.accessToken
                    ?: return@runCatching DriveAuthState.Error("No OAuth access token returned by Google Play Services")
                val email = fetchUserEmail(token) ?: cleanEmail
                cacheAuthorizedToken(token, email)
                DriveAuthState.Authorized(token, email)
            }
        }.getOrElse { e ->
            val msg = e.message.orEmpty()
            val isExpectedMissingOrCancelled = (e is ApiException && (
                e.statusCode == CommonStatusCodes.CANCELED ||
                e.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED ||
                msg.contains("28433") ||
                msg.contains("matching credential", ignoreCase = true)
            )) || msg.contains("28433") || msg.contains("matching credential", ignoreCase = true)

            if (isExpectedMissingOrCancelled) {
                Log.w(TAG, "authorizeDrive: No matching Google credential on device or user cancelled: $msg")
            } else {
                Log.e(TAG, "authorizeDrive failed", e)
            }
            DriveAuthState.Error(formatAuthException(e))
        }
    }

    suspend fun handleAuthorizationIntentResult(
        data: Intent?,
        activity: Activity? = null,
        knownEmail: String? = null
    ): DriveAuthState = withContext(Dispatchers.IO) {
        runCatching {
            val authClient = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context)
            }
            val result = authClient.getAuthorizationResultFromIntent(data)
            val token = result.accessToken
                ?: return@runCatching DriveAuthState.Error(
                    "Google Drive authorization was cancelled or blocked (verify OAuth consent screen & test user access)."
                )
            val email = fetchUserEmail(token) ?: knownEmail?.trim()?.takeIf { it.isNotBlank() }
            cacheAuthorizedToken(token, email)
            DriveAuthState.Authorized(token, email)
        }.getOrElse { e ->
            val msg = e.message.orEmpty()
            val isExpectedMissingOrCancelled = (e is ApiException && (
                e.statusCode == CommonStatusCodes.CANCELED ||
                e.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED ||
                msg.contains("28433") ||
                msg.contains("matching credential", ignoreCase = true)
            )) || msg.contains("28433") || msg.contains("matching credential", ignoreCase = true)

            if (isExpectedMissingOrCancelled) {
                Log.w(TAG, "handleAuthorizationIntentResult: Cancelled or no matching credential: $msg")
            } else {
                Log.e(TAG, "handleAuthorizationIntentResult failed", e)
            }
            DriveAuthState.Error(formatAuthException(e))
        }
    }

    private fun formatAuthException(e: Throwable): String {
        val msg = e.message.orEmpty()
        if (msg.contains("28433") || msg.contains("matching credential", ignoreCase = true)) {
            return "No matching Google account credential found on this device. Please add a Google account in Android Settings."
        }
        if (e is ApiException) {
            return when (e.statusCode) {
                CommonStatusCodes.DEVELOPER_ERROR ->
                    "OAuth configuration mismatch (code 10). Ensure this app's signing SHA-1 and package name match the Android OAuth client in Google Cloud Console."
                CommonStatusCodes.NETWORK_ERROR ->
                    "Network unavailable while connecting to Google Drive."
                CommonStatusCodes.SIGN_IN_REQUIRED ->
                    "Google sign-in required to authorize Google Drive."
                CommonStatusCodes.CANCELED ->
                    "Google Drive authorization was cancelled or no matching Google account found on this device."
                else -> "Google Drive auth error (${e.statusCode}): ${e.localizedMessage ?: "Unknown"}"
            }
        }
        val localized = e.localizedMessage ?: e.message ?: "Google Play Services authorization unavailable"
        if (localized.contains("28433") || localized.contains("matching credential", ignoreCase = true)) {
            return "No matching Google account credential found on this device. Please add a Google account in Android Settings."
        }
        return localized
    }

    private suspend fun <T> withFreshDriveToken(
        activity: Activity?,
        knownEmail: String?,
        interactive: Boolean,
        onNeedsConsent: (PendingIntent, String?) -> T,
        onError: (String) -> T,
        block: suspend (accessToken: String, resolvedEmail: String?) -> T
    ): T {
        return when (val auth = authorizeDrive(activity = activity, knownEmail = knownEmail, forceRefresh = false)) {
            is DriveAuthState.NeedsConsent -> {
                if (interactive) onNeedsConsent(auth.pendingIntent, auth.email)
                else onError("Google Drive permission required. Open Backup Settings and tap Reconnect.")
            }
            is DriveAuthState.Error -> onError(auth.message)
            is DriveAuthState.Authorized -> {
                try {
                    block(auth.accessToken, auth.email ?: knownEmail)
                } catch (httpErr: DriveHttpException) {
                    if (httpErr.httpCode == 401) {
                        clearTokenCache()
                        when (val retryAuth = authorizeDrive(activity = activity, knownEmail = knownEmail, forceRefresh = true)) {
                            is DriveAuthState.Authorized -> {
                                try {
                                    block(retryAuth.accessToken, retryAuth.email ?: knownEmail)
                                } catch (retryErr: Exception) {
                                    onError(retryErr.localizedMessage ?: "Google Drive request failed after token refresh.")
                                }
                            }
                            is DriveAuthState.NeedsConsent -> {
                                if (interactive) onNeedsConsent(retryAuth.pendingIntent, retryAuth.email)
                                else onError("Google Drive session expired. Open Backup Settings and tap Reconnect.")
                            }
                            is DriveAuthState.Error -> onError(retryAuth.message)
                        }
                    } else {
                        onError(httpErr.message)
                    }
                } catch (e: Exception) {
                    onError(e.localizedMessage ?: "Google Drive operation failed")
                }
            }
        }
    }

    suspend fun uploadVersionedBackup(
        archiveBytes: ByteArray,
        fileName: String = buildVersionedFileName(),
        interactive: Boolean,
        activity: Activity? = null,
        knownEmail: String? = null,
        retentionCount: Int = 10,
        encrypted: Boolean = false,
        onProgress: (bytesSent: Long, totalBytes: Long, percent: Int) -> Unit = { _, _, _ -> }
    ): DriveSyncResult = withContext(Dispatchers.IO) {
        saveLocalMirrorBytes(archiveBytes)
        withFreshDriveToken(
            activity = activity,
            knownEmail = knownEmail,
            interactive = interactive,
            onNeedsConsent = { pi, email -> DriveSyncResult.NeedsConsent(pi, email) },
            onError = { msg -> DriveSyncResult.Error(msg) }
        ) { accessToken, resolvedEmail ->
            val folderId = ensureBackupFolder(accessToken, resolvedEmail)
            val uploadedId = createFileWithProgress(
                accessToken = accessToken,
                fileName = fileName,
                parentFolderId = folderId,
                contentBytes = archiveBytes,
                encrypted = encrypted,
                onProgress = onProgress
            )
            runCatching {
                uploadOrUpdateFileBytes(
                    accessToken = accessToken,
                    fileName = APPDATA_LATEST_FILENAME,
                    spaces = "appDataFolder",
                    parentFolder = "appDataFolder",
                    contentBytes = archiveBytes
                )
            }.onFailure { err ->
                Log.w(TAG, "appDataFolder mirror upload warning", err)
            }

            val pruned = if (retentionCount > 0) {
                runCatching {
                    pruneOldBackupsInFolder(
                        accessToken = accessToken,
                        folderId = folderId,
                        keepLatest = retentionCount.coerceIn(1, 50),
                        protectedFileId = uploadedId
                    )
                }.getOrDefault(0)
            } else 0

            DriveSyncResult.Success(
                email = resolvedEmail?.takeIf { it.isNotBlank() },
                timestamp = System.currentTimeMillis(),
                fileId = uploadedId,
                channelLabel = "Google Drive ($BACKUP_FOLDER_NAME)",
                fileName = fileName,
                sizeBytes = archiveBytes.size.toLong(),
                prunedCount = pruned
            )
        }
    }

    suspend fun uploadBackup(
        jsonContent: String,
        interactive: Boolean,
        activity: Activity? = null,
        knownEmail: String? = null,
        onProgress: (bytesSent: Long, totalBytes: Long, percent: Int) -> Unit = { _, _, _ -> }
    ): DriveSyncResult {
        val bytes = jsonContent.toByteArray(Charsets.UTF_8)
        return uploadVersionedBackup(
            archiveBytes = bytes,
            fileName = buildVersionedFileName(),
            interactive = interactive,
            activity = activity,
            knownEmail = knownEmail,
            retentionCount = 10,
            encrypted = false,
            onProgress = onProgress
        )
    }

    suspend fun listBackups(
        interactive: Boolean,
        activity: Activity? = null,
        knownEmail: String? = null
    ): DriveHistoryResult = withContext(Dispatchers.IO) {
        withFreshDriveToken(
            activity = activity,
            knownEmail = knownEmail,
            interactive = interactive,
            onNeedsConsent = { pi, email -> DriveHistoryResult.NeedsConsent(pi, email) },
            onError = { msg -> DriveHistoryResult.Error(msg) }
        ) { accessToken, resolvedEmail ->
            val items = mutableListOf<DriveBackupHistoryItem>()
            val seenIds = mutableSetOf<String>()

            val folderId = findBackupFolder(accessToken)
            if (folderId != null) {
                val folderFiles = listFilesInFolder(accessToken, folderId)
                folderFiles.forEach { file ->
                    if (seenIds.add(file.id)) {
                        items += DriveBackupHistoryItem(
                            fileId = file.id,
                            fileName = file.name,
                            modifiedTimeIso = file.modifiedTime.orEmpty(),
                            modifiedAtMillis = parseIso8601ToMillis(file.modifiedTime),
                            sizeBytes = file.size?.toLongOrNull() ?: 0L,
                            folderName = BACKUP_FOLDER_NAME,
                            encrypted = file.appEncrypted,
                            isLegacy = file.name.endsWith(".json", ignoreCase = true)
                        )
                    }
                }
            }

            findFile(accessToken, LEGACY_VISIBLE_FILENAME, "drive")?.let { legacy ->
                if (seenIds.add(legacy.id)) {
                    items += DriveBackupHistoryItem(
                        fileId = legacy.id,
                        fileName = legacy.name,
                        modifiedTimeIso = legacy.modifiedTime.orEmpty(),
                        modifiedAtMillis = parseIso8601ToMillis(legacy.modifiedTime),
                        sizeBytes = legacy.size?.toLongOrNull() ?: 0L,
                        folderName = "My Drive (Legacy)",
                        encrypted = false,
                        isLegacy = true
                    )
                }
            }

            if (items.isEmpty()) {
                val appDataV2 = findFile(accessToken, APPDATA_LATEST_FILENAME, "appDataFolder")
                    ?: findFile(accessToken, LEGACY_FINPLAY_APPDATA_FILENAME, "appDataFolder")
                val appDataLegacy = findFile(accessToken, LEGACY_APPDATA_FILENAME, "appDataFolder")
                listOfNotNull(appDataV2, appDataLegacy).forEach { hidden ->
                    if (seenIds.add(hidden.id)) {
                        items += DriveBackupHistoryItem(
                            fileId = hidden.id,
                            fileName = hidden.name,
                            modifiedTimeIso = hidden.modifiedTime.orEmpty(),
                            modifiedAtMillis = parseIso8601ToMillis(hidden.modifiedTime),
                            sizeBytes = hidden.size?.toLongOrNull() ?: 0L,
                            folderName = "App Data Mirror",
                            encrypted = false,
                            isLegacy = hidden.name.endsWith(".json", ignoreCase = true)
                        )
                    }
                }
            }

            val sorted = items.sortedByDescending { it.modifiedAtMillis }
            DriveHistoryResult.Success(items = sorted, email = resolvedEmail)
        }
    }

    suspend fun downloadBackupById(
        fileId: String,
        fileName: String = "",
        modifiedTimeIso: String? = null,
        interactive: Boolean = true,
        activity: Activity? = null,
        knownEmail: String? = null,
        onProgress: (bytesRead: Long, totalBytes: Long, percent: Int) -> Unit = { _, _, _ -> }
    ): DriveRestoreResult = withContext(Dispatchers.IO) {
        withFreshDriveToken(
            activity = activity,
            knownEmail = knownEmail,
            interactive = interactive,
            onNeedsConsent = { pi, email -> DriveRestoreResult.NeedsConsent(pi, email) },
            onError = { msg -> DriveRestoreResult.Error(msg) }
        ) { accessToken, resolvedEmail ->
            val payload = downloadFileWithProgress(accessToken, fileId, onProgress)
            DriveRestoreResult.Success(
                jsonPayload = payload,
                email = resolvedEmail,
                modifiedTime = modifiedTimeIso,
                fileId = fileId,
                channelLabel = "Google Drive",
                fileName = fileName
            )
        }
    }

    suspend fun deleteBackupById(
        fileId: String,
        interactive: Boolean = true,
        activity: Activity? = null,
        knownEmail: String? = null
    ): DriveDeleteResult = withContext(Dispatchers.IO) {
        withFreshDriveToken(
            activity = activity,
            knownEmail = knownEmail,
            interactive = interactive,
            onNeedsConsent = { pi, email -> DriveDeleteResult.NeedsConsent(pi, email) },
            onError = { msg -> DriveDeleteResult.Error(msg) }
        ) { accessToken, _ ->
            deleteFile(accessToken, fileId)
            DriveDeleteResult.Success
        }
    }

    suspend fun restoreLatestBackup(
        interactive: Boolean = true,
        activity: Activity? = null,
        knownEmail: String? = null,
        onProgress: (bytesRead: Long, totalBytes: Long, percent: Int) -> Unit = { _, _, _ -> }
    ): DriveRestoreResult = withContext(Dispatchers.IO) {
        when (val listRes = listBackups(interactive = interactive, activity = activity, knownEmail = knownEmail)) {
            is DriveHistoryResult.NeedsConsent -> DriveRestoreResult.NeedsConsent(listRes.pendingIntent, listRes.email)
            is DriveHistoryResult.Error -> DriveRestoreResult.Error(listRes.message)
            is DriveHistoryResult.Success -> {
                val newest = listRes.items.firstOrNull()
                    ?: return@withContext DriveRestoreResult.NotFound(listRes.email ?: knownEmail)
                downloadBackupById(
                    fileId = newest.fileId,
                    fileName = newest.fileName,
                    modifiedTimeIso = newest.modifiedTimeIso.takeIf { it.isNotBlank() },
                    interactive = interactive,
                    activity = activity,
                    knownEmail = listRes.email ?: knownEmail,
                    onProgress = onProgress
                )
            }
        }
    }

    suspend fun runDiagnostics(
        knownEmail: String?,
        networkOnline: Boolean,
        lastError: String = ""
    ): DriveConnectionDiagnostics = withContext(Dispatchers.IO) {
        val playErr = checkPlayServices()
        val webClientConfigured = resolveWebClientId(context).isNotBlank()
        val firebaseSignedIn = runCatching { Firebase.auth.currentUser != null }.getOrDefault(false)
        var driveScopeGranted = false
        var driveApiReachable = false
        var folderExists = false
        var backupCount = 0
        var diagnosticError = lastError

        if (playErr != null) {
            diagnosticError = "Google Play Services unavailable: $playErr"
        } else if (!networkOnline) {
            diagnosticError = "Device is offline. Connect to the internet to test Google Drive API."
        } else if (!knownEmail.isNullOrBlank()) {
            when (val auth = authorizeDrive(activity = null, knownEmail = knownEmail, forceRefresh = false)) {
                is DriveAuthState.Authorized -> {
                    driveScopeGranted = true
                    runCatching {
                        val folderId = findBackupFolder(auth.accessToken)
                        driveApiReachable = true
                        folderExists = folderId != null
                        if (folderId != null) {
                            backupCount = listFilesInFolder(auth.accessToken, folderId).size
                        }
                    }.onFailure { err ->
                        driveApiReachable = false
                        diagnosticError = err.localizedMessage ?: "Google Drive API check failed."
                    }
                }
                is DriveAuthState.NeedsConsent -> {
                    driveScopeGranted = false
                    diagnosticError = "Google Drive OAuth permission has not been granted yet. Tap Connect / Reconnect to approve Drive access."
                }
                is DriveAuthState.Error -> {
                    driveScopeGranted = false
                    diagnosticError = auth.message
                }
            }
        } else {
            diagnosticError = "No Google account connected yet."
        }

        DriveConnectionDiagnostics(
            playServicesAvailable = playErr == null,
            webClientConfigured = webClientConfigured,
            networkOnline = networkOnline,
            googleAccountSignedIn = !knownEmail.isNullOrBlank() || firebaseSignedIn,
            driveScopeGranted = driveScopeGranted,
            driveApiReachable = driveApiReachable,
            backupFolderExists = folderExists,
            backupCountOnDrive = backupCount,
            connectedEmail = knownEmail.orEmpty(),
            lastErrorMessage = diagnosticError,
            checkedAt = System.currentTimeMillis()
        )
    }

    fun saveLocalMirror(jsonContent: String): File {
        return saveLocalMirrorBytes(jsonContent.toByteArray(Charsets.UTF_8))
    }

    fun saveLocalMirrorBytes(bytes: ByteArray): File {
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val file = File(dir, "latest_backup.fpb")
        file.writeBytes(bytes)
        return file
    }

    fun readLocalMirror(): String? {
        val dir = File(context.filesDir, "backups")
        val v2File = File(dir, "latest_backup.fpb")
        if (v2File.exists()) return v2File.readText(Charsets.UTF_8)
        val legacyFile = File(dir, "latest_backup.json")
        return if (legacyFile.exists()) legacyFile.readText(Charsets.UTF_8) else null
    }

    fun savePreRestoreSafetySnapshot(archiveBytes: ByteArray): File {
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val file = File(dir, "pre_restore_safety.fpb")
        file.writeBytes(archiveBytes)
        return file
    }

    private fun fetchUserEmail(accessToken: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer $accessToken")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "userinfo HTTP ${resp.code}")
                    return@use null
                }
                val body = resp.body?.string() ?: return@use null
                jsonParser.parseToJsonElement(body).jsonObject["email"]?.jsonPrimitive?.content
            }
        }.getOrNull()
    }

    private fun ensureBackupFolder(accessToken: String, emailKey: String?): String {
        val key = emailKey.orEmpty().lowercase(Locale.US)
        cachedFolderId?.let { (cachedKey, cachedId) ->
            if (cachedKey == key && cachedId.isNotBlank()) {
                return cachedId
            }
        }
        val existing = findBackupFolder(accessToken)
        if (existing != null) {
            cachedFolderId = key to existing
            return existing
        }
        val metadataObj = buildJsonObject {
            put("name", BACKUP_FOLDER_NAME)
            put("mimeType", FOLDER_MIME_TYPE)
        }
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(metadataObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw DriveHttpException(resp.code, body, diagnoseDriveHttpError(resp.code, body))
            }
            val id = jsonParser.parseToJsonElement(body).jsonObject["id"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Google Drive did not return a folder ID.")
            cachedFolderId = key to id
            return id
        }
    }

    private fun findBackupFolder(accessToken: String): String? {
        val query = "name='$BACKUP_FOLDER_NAME' and mimeType='$FOLDER_MIME_TYPE' and trashed=false"
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?spaces=drive&q=$encodedQ&fields=files(id,name)&orderBy=modifiedTime desc"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw DriveHttpException(resp.code, body, diagnoseDriveHttpError(resp.code, body))
            }
            val files = jsonParser.parseToJsonElement(body).jsonObject["files"]?.jsonArray ?: return null
            return files.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
        }
    }

    private data class ExtendedDriveFile(
        val id: String,
        val name: String,
        val modifiedTime: String?,
        val size: String?,
        val appEncrypted: Boolean = false
    )

    private fun listFilesInFolder(accessToken: String, folderId: String): List<ExtendedDriveFile> {
        val query = "'$folderId' in parents and trashed=false and mimeType!='$FOLDER_MIME_TYPE'"
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val url =
            "https://www.googleapis.com/drive/v3/files?spaces=drive&q=$encodedQ&fields=files(id,name,modifiedTime,size,appProperties)&orderBy=modifiedTime desc&pageSize=50"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw DriveHttpException(resp.code, body, diagnoseDriveHttpError(resp.code, body))
            }
            val files = jsonParser.parseToJsonElement(body).jsonObject["files"]?.jsonArray ?: return emptyList()
            return files.mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val appProps = runCatching { obj["appProperties"]?.jsonObject }.getOrNull()
                val encrypted = appProps?.get("encrypted")?.jsonPrimitive?.content == "true"
                ExtendedDriveFile(
                    id = id,
                    name = name,
                    modifiedTime = obj["modifiedTime"]?.jsonPrimitive?.content,
                    size = obj["size"]?.jsonPrimitive?.content,
                    appEncrypted = encrypted
                )
            }
        }
    }

    private fun pruneOldBackupsInFolder(
        accessToken: String,
        folderId: String,
        keepLatest: Int,
        protectedFileId: String
    ): Int {
        val files = listFilesInFolder(accessToken, folderId)
            .filter { it.name.startsWith(VERSIONED_PREFIX) }
        if (files.size <= keepLatest) return 0
        var pruned = 0
        files.drop(keepLatest).forEach { oldFile ->
            if (oldFile.id != protectedFileId) {
                runCatching {
                    deleteFile(accessToken, oldFile.id)
                    pruned++
                }.onFailure { err ->
                    Log.w(TAG, "Retention cleanup warning for ${oldFile.name}", err)
                }
            }
        }
        return pruned
    }

    private fun createFileWithProgress(
        accessToken: String,
        fileName: String,
        parentFolderId: String,
        contentBytes: ByteArray,
        encrypted: Boolean,
        onProgress: (bytesSent: Long, totalBytes: Long, percent: Int) -> Unit
    ): String {
        val metadataObj = buildJsonObject {
            put("name", fileName)
            put("mimeType", ARCHIVE_MIME_TYPE)
            putJsonArray("parents") { add(JsonPrimitive(parentFolderId)) }
            put("appProperties", buildJsonObject {
                put("app", "FynPlayPro")
                put("formatVersion", BackupArchiveCodec.BACKUP_FORMAT_VERSION.toString())
                put("encrypted", encrypted.toString())
            })
        }
        val mediaBody = ProgressRequestBody(
            content = contentBytes,
            mediaType = "$ARCHIVE_MIME_TYPE; charset=utf-8".toMediaType(),
            onProgress = onProgress
        )
        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(mediaBody)
            .build()

        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,size,modifiedTime")
            .header("Authorization", "Bearer $accessToken")
            .post(multipart)
            .build()

        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                if (resp.code == 404) {
                    cachedFolderId = null
                }
                throw DriveHttpException(resp.code, body, diagnoseDriveHttpError(resp.code, body))
            }
            val parsed = jsonParser.parseToJsonElement(body).jsonObject
            return parsed["id"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Google Drive did not return an uploaded file ID.")
        }
    }

    private fun findFile(accessToken: String, fileName: String, spaces: String): DriveFileMetadata? {
        val query = "name='$fileName' and trashed=false"
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val url =
            "https://www.googleapis.com/drive/v3/files?spaces=$spaces&q=$encodedQ&fields=files(id,name,modifiedTime,size)&orderBy=modifiedTime desc"
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "findFile($fileName, $spaces) HTTP ${resp.code}")
                    return@use null
                }
                val body = resp.body?.string() ?: return@use null
                val files = jsonParser.parseToJsonElement(body).jsonObject["files"]?.jsonArray ?: return@use null
                val first = files.firstOrNull()?.jsonObject ?: return@use null
                DriveFileMetadata(
                    id = first["id"]?.jsonPrimitive?.content ?: return@use null,
                    name = first["name"]?.jsonPrimitive?.content ?: fileName,
                    modifiedTime = first["modifiedTime"]?.jsonPrimitive?.content,
                    size = first["size"]?.jsonPrimitive?.content
                )
            }
        }.getOrNull()
    }

    private fun uploadOrUpdateFileBytes(
        accessToken: String,
        fileName: String,
        spaces: String,
        parentFolder: String?,
        contentBytes: ByteArray
    ): String {
        val existing = findFile(accessToken, fileName, spaces)
        val metadataObj = buildJsonObject {
            put("name", fileName)
            put("mimeType", ARCHIVE_MIME_TYPE)
            if (existing == null && parentFolder != null) {
                putJsonArray("parents") { add(JsonPrimitive(parentFolder)) }
            }
        }
        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(contentBytes.toRequestBody("$ARCHIVE_MIME_TYPE; charset=utf-8".toMediaType()))
            .build()

        val request = if (existing != null) {
            Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files/${existing.id}?uploadType=multipart")
                .header("Authorization", "Bearer $accessToken")
                .patch(multipart)
                .build()
        } else {
            Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
                .header("Authorization", "Bearer $accessToken")
                .post(multipart)
                .build()
        }

        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw DriveHttpException(resp.code, body, diagnoseDriveHttpError(resp.code, body))
            }
            val parsed = jsonParser.parseToJsonElement(body).jsonObject
            return parsed["id"]?.jsonPrimitive?.content ?: existing?.id ?: "uploaded"
        }
    }

    private fun downloadFileWithProgress(
        accessToken: String,
        fileId: String,
        onProgress: (bytesRead: Long, totalBytes: Long, percent: Int) -> Unit
    ): String {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $accessToken")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw DriveHttpException(resp.code, errBody, diagnoseDriveHttpError(resp.code, errBody))
            }
            val responseBody = resp.body ?: throw IllegalStateException("Empty Google Drive response body")
            val total = responseBody.contentLength()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var bytesReadTotal = 0L
            var lastPct = -1
            responseBody.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    out.write(buffer, 0, read)
                    bytesReadTotal += read
                    if (total > 0L) {
                        val pct = ((bytesReadTotal * 100L) / total).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(bytesReadTotal, total, pct)
                        }
                    } else {
                        onProgress(bytesReadTotal, bytesReadTotal, 50)
                    }
                }
            }
            onProgress(bytesReadTotal, bytesReadTotal.coerceAtLeast(1L), 100)
            return out.toByteArray().toString(Charsets.UTF_8)
        }
    }

    private fun deleteFile(accessToken: String, fileId: String) {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId")
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 404) {
                val errBody = resp.body?.string().orEmpty()
                throw DriveHttpException(resp.code, errBody, diagnoseDriveHttpError(resp.code, errBody))
            }
        }
    }
}
