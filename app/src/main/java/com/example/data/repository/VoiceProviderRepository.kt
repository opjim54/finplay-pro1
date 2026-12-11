package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.domain.voice.VoiceAlertLevel
import com.example.domain.voice.VoiceMonthlyUsageRecord
import com.example.domain.voice.VoiceProviderConfig
import com.example.domain.voice.VoiceProviderQuotaManager
import com.example.domain.voice.VoiceProviderStatus
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages WarLand Multi-Account Agora Voice Provider configurations and monthly usage history.
 *
 * SECURITY:
 * - Uses the app's named Firestore database (`R.string.firestore_database_id`).
 * - NEVER stores Agora App Certificates or RTC tokens locally or in Firestore — only
 *   the Firebase Secret Manager key name (e.g. `AGORA_CERT_ACCOUNT_A`).
 * - Supports full offline resilience with local SharedPreferences caching and automatic
 *   Firestore synchronization when an authorized admin is signed in.
 */
class VoiceProviderRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _providers = MutableStateFlow<List<VoiceProviderConfig>>(loadLocalProviders())
    val providers: StateFlow<List<VoiceProviderConfig>> = _providers.asStateFlow()

    private val _monthlyHistory = MutableStateFlow<List<VoiceMonthlyUsageRecord>>(loadLocalHistory())
    val monthlyHistory: StateFlow<List<VoiceMonthlyUsageRecord>> = _monthlyHistory.asStateFlow()

    private var providersListener: ListenerRegistration? = null
    private var historyListener: ListenerRegistration? = null

    private fun firestoreOrNull(): FirebaseFirestore? = runCatching {
        val dbId = context.getString(R.string.firestore_database_id)
        FirebaseFirestore.getInstance(dbId)
    }.getOrNull()

    private fun isFirebaseSignedIn(): Boolean = runCatching {
        FirebaseAuth.getInstance().currentUser != null
    }.getOrDefault(false)

    fun startRealtimeSync() {
        val db = firestoreOrNull() ?: return
        if (!isFirebaseSignedIn()) return

        if (providersListener == null) {
            providersListener = db.collection(COL_PROVIDERS)
                .orderBy("priority", Query.Direction.ASCENDING)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.d(TAG, "Voice providers sync listener notice: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap == null || snap.isEmpty) return@addSnapshotListener
                    val remote = snap.documents.mapNotNull { doc ->
                        runCatching {
                            val appId = doc.getString("appId").orEmpty()
                            val secretKey = doc.getString("secretKeyName").orEmpty()
                            if (appId.isBlank() || secretKey.isBlank()) return@mapNotNull null
                            val status = runCatching {
                                VoiceProviderStatus.valueOf(doc.getString("status").orEmpty().uppercase())
                            }.getOrDefault(VoiceProviderStatus.STANDBY)
                            val recTs = doc.getTimestamp("lastReconciledAt")?.toDate()?.time
                            VoiceProviderConfig(
                                providerId = doc.getString("providerId") ?: doc.id,
                                accountName = doc.getString("accountName") ?: doc.id,
                                appId = appId,
                                secretKeyName = secretKey,
                                status = status,
                                priority = (doc.getLong("priority") ?: 10L).toInt(),
                                monthlyThresholdMinutes = doc.getDouble("monthlyThresholdMinutes")
                                    ?: VoiceProviderQuotaManager.DEFAULT_THRESHOLD_MINUTES,
                                safetyMarginPercent = doc.getDouble("safetyMarginPercent")
                                    ?: VoiceProviderQuotaManager.DEFAULT_SAFETY_MARGIN_PERCENT,
                                monthlyParticipantMinutes = doc.getDouble("monthlyParticipantMinutes") ?: 0.0,
                                currentPeriodKey = doc.getString("currentPeriodKey")
                                    ?: VoiceProviderQuotaManager.currentUtcPeriodKey(),
                                activeSessions = (doc.getLong("activeSessions") ?: 0L).toInt(),
                                lastReconciledMinutes = doc.getDouble("lastReconciledMinutes") ?: 0.0,
                                reconciliationDeltaMinutes = doc.getDouble("reconciliationDeltaMinutes") ?: 0.0,
                                lastReconciledAtMillis = recTs,
                                lastReconciledBy = doc.getString("lastReconciledBy").orEmpty()
                            )
                        }.getOrNull()
                    }
                    if (remote.isNotEmpty()) {
                        _providers.value = remote.sortedBy { it.priority }
                        saveLocalProviders(_providers.value)
                    }
                }
        }

        if (historyListener == null) {
            historyListener = db.collection(COL_MONTHLY_USAGE)
                .orderBy("periodKey", Query.Direction.DESCENDING)
                .limit(36)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.d(TAG, "Voice monthly history sync notice: ${err.message}")
                        return@addSnapshotListener
                    }
                    if (snap == null) return@addSnapshotListener
                    val records = snap.documents.mapNotNull { doc ->
                        runCatching {
                            val alert = runCatching {
                                VoiceAlertLevel.valueOf(doc.getString("alertLevel").orEmpty().uppercase())
                            }.getOrDefault(VoiceAlertLevel.NORMAL)
                            VoiceMonthlyUsageRecord(
                                recordId = doc.id,
                                providerId = doc.getString("providerId").orEmpty(),
                                accountName = doc.getString("accountName") ?: doc.getString("providerId").orEmpty(),
                                periodKey = doc.getString("periodKey").orEmpty(),
                                participantMinutes = doc.getDouble("participantMinutes") ?: 0.0,
                                reconciledMinutes = doc.getDouble("reconciledMinutes") ?: 0.0,
                                thresholdMinutes = doc.getDouble("thresholdMinutes")
                                    ?: VoiceProviderQuotaManager.DEFAULT_THRESHOLD_MINUTES,
                                effectiveLimitMinutes = doc.getDouble("effectiveLimitMinutes")
                                    ?: VoiceProviderQuotaManager.DEFAULT_THRESHOLD_MINUTES,
                                alertLevel = alert
                            )
                        }.getOrNull()
                    }
                    _monthlyHistory.value = records
                    saveLocalHistory(records)
                }
        }
    }

    fun stopRealtimeSync() {
        providersListener?.remove()
        providersListener = null
        historyListener?.remove()
        historyListener = null
    }

    suspend fun ensureCloudSeeded(): Result<Unit> = runCatching {
        val db = firestoreOrNull() ?: return@runCatching
        if (!isFirebaseSignedIn()) return@runCatching
        val existing = db.collection(COL_PROVIDERS).limit(1).get().await()
        if (!existing.isEmpty) return@runCatching

        val seeds = _providers.value.ifEmpty { VoiceProviderQuotaManager.defaultSeedProviders() }
        val batch = db.batch()
        for (p in seeds) {
            batch.set(db.collection(COL_PROVIDERS).document(p.providerId), toFirestoreMap(p, isCreate = true))
        }
        batch.commit().await()
    }

    suspend fun addOrUpdateProvider(
        accountName: String,
        appId: String,
        secretKeyName: String,
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double,
        priority: Int,
        status: VoiceProviderStatus,
        existingProviderId: String? = null
    ): Result<VoiceProviderConfig> = runCatching {
        val cleanName = accountName.trim()
        val cleanAppId = appId.trim().lowercase()
        val cleanSecretKey = secretKeyName.trim().uppercase()

        require(cleanName.length in 2..80) { "Account name must be 2–80 characters." }
        require(VoiceProviderQuotaManager.isValidAppId(cleanAppId)) {
            "Agora App ID must be a 32-character hexadecimal string."
        }
        require(VoiceProviderQuotaManager.isValidSecretKeyName(cleanSecretKey)) {
            "Secret Manager key must use UPPERCASE letters, digits, and underscores (e.g. AGORA_CERT_ACCOUNT_C)."
        }

        val currentList = _providers.value.toMutableList()
        val existing = existingProviderId?.let { id -> currentList.firstOrNull { it.providerId == id } }
        val providerId = existing?.providerId ?: buildProviderId(cleanName, currentList)
        val periodKey = existing?.currentPeriodKey ?: VoiceProviderQuotaManager.currentUtcPeriodKey()

        val updated = VoiceProviderConfig(
            providerId = providerId,
            accountName = cleanName,
            appId = cleanAppId,
            secretKeyName = cleanSecretKey,
            status = status,
            priority = priority.coerceIn(1, 1000),
            monthlyThresholdMinutes = monthlyThresholdMinutes.coerceIn(100.0, 10_000_000.0),
            safetyMarginPercent = safetyMarginPercent.coerceIn(0.0, 50.0),
            monthlyParticipantMinutes = existing?.monthlyParticipantMinutes ?: 0.0,
            currentPeriodKey = periodKey,
            activeSessions = existing?.activeSessions ?: 0,
            lastReconciledMinutes = existing?.lastReconciledMinutes ?: 0.0,
            reconciliationDeltaMinutes = existing?.reconciliationDeltaMinutes ?: 0.0,
            lastReconciledAtMillis = existing?.lastReconciledAtMillis,
            lastReconciledBy = existing?.lastReconciledBy.orEmpty()
        )

        val idx = currentList.indexOfFirst { it.providerId == providerId }
        if (idx >= 0) currentList[idx] = updated else currentList.add(updated)
        val sorted = currentList.sortedBy { it.priority }
        _providers.value = sorted
        saveLocalProviders(sorted)

        // Sync to Firestore if signed in as admin (never blocks local save)
        pushProviderToCloud(updated, isCreate = existing == null)
        updated
    }

    suspend fun updateProviderStatus(providerId: String, status: VoiceProviderStatus): Result<Unit> = runCatching {
        val current = _providers.value.firstOrNull { it.providerId == providerId }
            ?: error("Provider not found")
        val updated = current.copy(status = status)
        val next = _providers.value.map { if (it.providerId == providerId) updated else it }
        _providers.value = next
        saveLocalProviders(next)
        pushProviderToCloud(updated, isCreate = false)
    }

    suspend fun reconcileProviderUsage(
        providerId: String,
        verifiedMinutes: Double,
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double
    ): Result<VoiceProviderConfig> = runCatching {
        require(verifiedMinutes in 0.0..10_000_000.0) { "Verified minutes must be >= 0." }
        val current = _providers.value.firstOrNull { it.providerId == providerId }
            ?: error("Provider not found")
        val delta = verifiedMinutes - current.monthlyParticipantMinutes
        val nowMs = System.currentTimeMillis()
        val period = VoiceProviderQuotaManager.currentUtcPeriodKey(nowMs)
        val updated = current.copy(
            monthlyParticipantMinutes = verifiedMinutes,
            monthlyThresholdMinutes = monthlyThresholdMinutes.coerceIn(100.0, 10_000_000.0),
            safetyMarginPercent = safetyMarginPercent.coerceIn(0.0, 50.0),
            currentPeriodKey = period,
            lastReconciledMinutes = verifiedMinutes,
            reconciliationDeltaMinutes = delta,
            lastReconciledAtMillis = nowMs,
            lastReconciledBy = FirebaseAuth.getInstance().currentUser?.email ?: "Admin"
        )

        val next = _providers.value.map { if (it.providerId == providerId) updated else it }
        _providers.value = next
        saveLocalProviders(next)

        // Update local monthly history mirror
        val historyId = "${providerId}_$period"
        val rec = VoiceMonthlyUsageRecord(
            recordId = historyId,
            providerId = providerId,
            accountName = updated.accountName,
            periodKey = period,
            participantMinutes = verifiedMinutes,
            reconciledMinutes = verifiedMinutes,
            thresholdMinutes = updated.monthlyThresholdMinutes,
            effectiveLimitMinutes = updated.effectiveLimitMinutes,
            alertLevel = updated.alertLevel
        )
        val nextHist = _monthlyHistory.value.filterNot { it.recordId == historyId } + rec
        _monthlyHistory.value = nextHist.sortedByDescending { it.periodKey }
        saveLocalHistory(_monthlyHistory.value)

        pushProviderToCloud(updated, isCreate = false)
        updated
    }

    suspend fun deleteProvider(providerId: String): Result<Unit> = runCatching {
        val next = _providers.value.filterNot { it.providerId == providerId }
        _providers.value = next
        saveLocalProviders(next)
        val db = firestoreOrNull()
        if (db != null && isFirebaseSignedIn()) {
            runCatching { db.collection(COL_PROVIDERS).document(providerId).delete().await() }
        }
    }

    private suspend fun pushProviderToCloud(provider: VoiceProviderConfig, isCreate: Boolean) {
        val db = firestoreOrNull() ?: return
        if (!isFirebaseSignedIn()) return
        runCatching {
            val docRef = db.collection(COL_PROVIDERS).document(provider.providerId)
            val snap = docRef.get().await()
            val payload = toFirestoreMap(provider, isCreate = isCreate || !snap.exists())
            if (snap.exists()) {
                val createdAt = snap.getTimestamp("createdAt") ?: Timestamp.now()
                payload["createdAt"] = createdAt
                docRef.set(payload).await()
            } else {
                docRef.set(payload).await()
            }
        }.onFailure { err ->
            Log.d(TAG, "Cloud sync deferred for voice provider ${provider.providerId}: ${err.message}")
        }
    }

    private fun toFirestoreMap(p: VoiceProviderConfig, isCreate: Boolean): MutableMap<String, Any> {
        val map = mutableMapOf<String, Any>(
            "providerId" to p.providerId,
            "accountName" to p.accountName,
            "appId" to p.appId,
            "secretKeyName" to p.secretKeyName,
            "status" to p.status.name,
            "priority" to p.priority,
            "monthlyThresholdMinutes" to p.monthlyThresholdMinutes,
            "safetyMarginPercent" to p.safetyMarginPercent,
            "monthlyParticipantMinutes" to p.monthlyParticipantMinutes,
            "currentPeriodKey" to p.currentPeriodKey,
            "activeSessions" to p.activeSessions,
            "alertLevel" to p.alertLevel.name,
            "lastReconciledMinutes" to p.lastReconciledMinutes,
            "reconciliationDeltaMinutes" to p.reconciliationDeltaMinutes,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (p.lastReconciledAtMillis != null) {
            map["lastReconciledAt"] = Timestamp(java.util.Date(p.lastReconciledAtMillis))
        }
        if (p.lastReconciledBy.isNotBlank()) {
            map["lastReconciledBy"] = p.lastReconciledBy
        }
        if (isCreate) {
            map["createdAt"] = FieldValue.serverTimestamp()
        }
        return map
    }

    private fun buildProviderId(accountName: String, existing: List<VoiceProviderConfig>): String {
        val slug = accountName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "account" }
        var candidate = "agora_$slug"
        var n = 2
        while (existing.any { it.providerId == candidate }) {
            candidate = "agora_${slug}_$n"
            n++
        }
        return candidate
    }

    private fun loadLocalProviders(): List<VoiceProviderConfig> {
        val raw = prefs.getString(KEY_PROVIDERS_JSON, null)
        if (raw.isNullOrBlank()) {
            val seeds = VoiceProviderQuotaManager.defaultSeedProviders()
            saveLocalProviders(seeds)
            return seeds
        }
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<VoiceProviderConfig>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val status = runCatching {
                    VoiceProviderStatus.valueOf(o.optString("status", "STANDBY"))
                }.getOrDefault(VoiceProviderStatus.STANDBY)
                list.add(
                    VoiceProviderConfig(
                        providerId = o.getString("providerId"),
                        accountName = o.getString("accountName"),
                        appId = o.getString("appId"),
                        secretKeyName = o.getString("secretKeyName"),
                        status = status,
                        priority = o.optInt("priority", i + 1),
                        monthlyThresholdMinutes = o.optDouble(
                            "monthlyThresholdMinutes",
                            VoiceProviderQuotaManager.DEFAULT_THRESHOLD_MINUTES
                        ),
                        safetyMarginPercent = o.optDouble(
                            "safetyMarginPercent",
                            VoiceProviderQuotaManager.DEFAULT_SAFETY_MARGIN_PERCENT
                        ),
                        monthlyParticipantMinutes = o.optDouble("monthlyParticipantMinutes", 0.0),
                        currentPeriodKey = o.optString(
                            "currentPeriodKey",
                            VoiceProviderQuotaManager.currentUtcPeriodKey()
                        ),
                        activeSessions = o.optInt("activeSessions", 0),
                        lastReconciledMinutes = o.optDouble("lastReconciledMinutes", 0.0),
                        reconciliationDeltaMinutes = o.optDouble("reconciliationDeltaMinutes", 0.0),
                        lastReconciledAtMillis = if (o.has("lastReconciledAtMillis") && !o.isNull("lastReconciledAtMillis")) {
                            o.getLong("lastReconciledAtMillis")
                        } else null,
                        lastReconciledBy = o.optString("lastReconciledBy", "")
                    )
                )
            }
            list.ifEmpty { VoiceProviderQuotaManager.defaultSeedProviders() }
        }.getOrElse { VoiceProviderQuotaManager.defaultSeedProviders() }
    }

    private fun saveLocalProviders(list: List<VoiceProviderConfig>) {
        val arr = JSONArray()
        for (p in list) {
            val o = JSONObject()
            o.put("providerId", p.providerId)
            o.put("accountName", p.accountName)
            o.put("appId", p.appId)
            o.put("secretKeyName", p.secretKeyName)
            o.put("status", p.status.name)
            o.put("priority", p.priority)
            o.put("monthlyThresholdMinutes", p.monthlyThresholdMinutes)
            o.put("safetyMarginPercent", p.safetyMarginPercent)
            o.put("monthlyParticipantMinutes", p.monthlyParticipantMinutes)
            o.put("currentPeriodKey", p.currentPeriodKey)
            o.put("activeSessions", p.activeSessions)
            o.put("lastReconciledMinutes", p.lastReconciledMinutes)
            o.put("reconciliationDeltaMinutes", p.reconciliationDeltaMinutes)
            if (p.lastReconciledAtMillis != null) {
                o.put("lastReconciledAtMillis", p.lastReconciledAtMillis)
            }
            o.put("lastReconciledBy", p.lastReconciledBy)
            arr.put(o)
        }
        prefs.edit().putString(KEY_PROVIDERS_JSON, arr.toString()).apply()
    }

    private fun loadLocalHistory(): List<VoiceMonthlyUsageRecord> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<VoiceMonthlyUsageRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val alert = runCatching {
                    VoiceAlertLevel.valueOf(o.optString("alertLevel", "NORMAL"))
                }.getOrDefault(VoiceAlertLevel.NORMAL)
                list.add(
                    VoiceMonthlyUsageRecord(
                        recordId = o.getString("recordId"),
                        providerId = o.getString("providerId"),
                        accountName = o.getString("accountName"),
                        periodKey = o.getString("periodKey"),
                        participantMinutes = o.optDouble("participantMinutes", 0.0),
                        reconciledMinutes = o.optDouble("reconciledMinutes", 0.0),
                        thresholdMinutes = o.optDouble(
                            "thresholdMinutes",
                            VoiceProviderQuotaManager.DEFAULT_THRESHOLD_MINUTES
                        ),
                        effectiveLimitMinutes = o.optDouble(
                            "effectiveLimitMinutes",
                            VoiceProviderQuotaManager.DEFAULT_THRESHOLD_MINUTES
                        ),
                        alertLevel = alert
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun saveLocalHistory(list: List<VoiceMonthlyUsageRecord>) {
        val arr = JSONArray()
        for (r in list) {
            val o = JSONObject()
            o.put("recordId", r.recordId)
            o.put("providerId", r.providerId)
            o.put("accountName", r.accountName)
            o.put("periodKey", r.periodKey)
            o.put("participantMinutes", r.participantMinutes)
            o.put("reconciledMinutes", r.reconciledMinutes)
            o.put("thresholdMinutes", r.thresholdMinutes)
            o.put("effectiveLimitMinutes", r.effectiveLimitMinutes)
            o.put("alertLevel", r.alertLevel.name)
            arr.put(o)
        }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    companion object {
        private const val TAG = "VoiceProviderRepo"
        private const val PREFS_NAME = "warland_voice_providers_cache"
        private const val KEY_PROVIDERS_JSON = "providers_v1"
        private const val KEY_HISTORY_JSON = "history_v1"
        private const val COL_PROVIDERS = "voice_providers"
        private const val COL_MONTHLY_USAGE = "voice_usage_monthly"
    }
}
