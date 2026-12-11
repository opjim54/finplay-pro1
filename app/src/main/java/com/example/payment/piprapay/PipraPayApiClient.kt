package com.example.payment.piprapay

import com.example.BuildConfig
import com.example.update.UpdateUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Direct PipraPay REST API client (OkHttp) targeting the Admin-configured self-hosted PipraPay panel
 * (default: https://payment.jtblion.top).
 *
 * Security notes:
 * - Reads `BuildConfig.PIPRAPAY_API_KEY` injected via AI Studio Secrets (`.env` / `.env.example`).
 * - Enforces strict HTTPS base URL validation and strips `/admin` or trailing slashes safely.
 * - Never trusts redirect URLs alone — always calls `POST /api/verify-payments` to confirm `"completed"`.
 */
class PipraPayApiClient(
    private val apiKeyProvider: () -> String = { BuildConfig.PIPRAPAY_API_KEY }
) {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun isApiKeyConfigured(): Boolean {
        val key = sanitizeApiKey(apiKeyProvider())
        return key.isNotEmpty() && key != PipraPayDefaults.API_KEY_PLACEHOLDER
    }

    suspend fun createCharge(
        rawBaseUrl: String,
        fullName: String,
        emailOrMobile: String,
        amount: Double,
        currency: String = PipraPayDefaults.DEFAULT_CURRENCY,
        orderId: String,
        localUserId: Long,
        firebaseUid: String?,
        preferredMethod: String = ""
    ): Result<PipraPayChargeResult> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = requireConfiguredApiKey()
            val cleanBaseUrl = normalizeAndValidateBaseUrl(rawBaseUrl).getOrThrow()
            require(amount > 0.0) { "Deposit amount must be greater than zero." }

            val cleanMethod = preferredMethod.trim()
            val formattedAmount = String.format(Locale.US, "%.2f", amount)
            val metadata = JSONObject().apply {
                put("order_id", orderId)
                put("local_user_id", localUserId.toString())
                if (!firebaseUid.isNullOrBlank()) {
                    put("firebase_uid", firebaseUid)
                }
                if (cleanMethod.isNotEmpty()) {
                    put("preferred_method", cleanMethod)
                }
                put("app", "FynPlayPro")
            }

            val payload = JSONObject().apply {
                put("full_name", fullName.trim().ifBlank { "FynPlay Player" })
                put("email_mobile", emailOrMobile.trim().ifBlank { "player@fynplay.app" })
                put("amount", formattedAmount)
                put("currency", currency.trim().uppercase().ifBlank { PipraPayDefaults.DEFAULT_CURRENCY })
                put("metadata", metadata)
                put("redirect_url", PipraPayDefaults.REDIRECT_SUCCESS_URL)
                put("cancel_url", PipraPayDefaults.REDIRECT_CANCEL_URL)
                put("return_type", "GET")
            }

            fun executeCharge(path: String): Pair<Int, String> {
                val request = Request.Builder()
                    .url("$cleanBaseUrl$path")
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("mh-piprapay-api-key", apiKey)
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    return response.code to response.body?.string().orEmpty()
                }
            }

            var (code, rawBody) = executeCharge(PipraPayDefaults.PATH_CREATE_CHARGE)
            if (code == 404 || code == 405) {
                val fallback = executeCharge(PipraPayDefaults.PATH_CHECKOUT_REDIRECT)
                code = fallback.first
                rawBody = fallback.second
            }

            if (code !in 200..299) {
                throw IllegalStateException(
                    formatGatewayError(rawBody, code, "PipraPay create-charge failed (HTTP $code).")
                )
            }
            parseCreateChargeResponse(rawBody, orderId, amount, cleanBaseUrl).getOrThrow()
        }
    }

    suspend fun verifyPayment(
        rawBaseUrl: String,
        ppId: String
    ): Result<PipraPayVerificationResult> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = requireConfiguredApiKey()
            val cleanBaseUrl = normalizeAndValidateBaseUrl(rawBaseUrl).getOrThrow()
            val cleanPpId = ppId.trim()
            require(cleanPpId.isNotEmpty()) { "Missing PipraPay transaction ID (pp_id)." }

            val payloadStr = JSONObject().apply {
                put("pp_id", cleanPpId)
            }.toString()

            fun executeVerify(path: String): Pair<Int, String> {
                val request = Request.Builder()
                    .url("$cleanBaseUrl$path")
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("mh-piprapay-api-key", apiKey)
                    .post(payloadStr.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    return response.code to response.body?.string().orEmpty()
                }
            }

            var (code, rawBody) = executeVerify(PipraPayDefaults.PATH_VERIFY_PAYMENT)
            if (code == 404 || code == 405) {
                val fallback = executeVerify(PipraPayDefaults.PATH_VERIFY_PAYMENT_LEGACY)
                code = fallback.first
                rawBody = fallback.second
            }

            if (code !in 200..299) {
                throw IllegalStateException(
                    formatGatewayError(rawBody, code, "PipraPay verification failed (HTTP $code).")
                )
            }
            parseVerifyPaymentResponse(rawBody, cleanPpId).getOrThrow()
        }
    }

    /**
     * Issues a PipraPay gateway refund via `POST {baseUrl}/api/refund-payment`.
     */
    suspend fun refundPayment(
        rawBaseUrl: String,
        ppId: String
    ): Result<PipraPayRefundResult> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = requireConfiguredApiKey()
            val cleanBaseUrl = normalizeAndValidateBaseUrl(rawBaseUrl).getOrThrow()
            val cleanPpId = ppId.trim()
            require(cleanPpId.isNotEmpty()) { "Missing PipraPay transaction ID (pp_id) for refund." }

            val payload = JSONObject().apply {
                put("pp_id", cleanPpId)
            }

            val request = Request.Builder()
                .url("$cleanBaseUrl${PipraPayDefaults.PATH_REFUND_PAYMENT}")
                .header("accept", "application/json")
                .header("content-type", "application/json")
                .header("mh-piprapay-api-key", apiKey)
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(
                        formatGatewayError(rawBody, response.code, "PipraPay refund failed (HTTP ${response.code}).")
                    )
                }
                parseRefundPaymentResponse(rawBody, cleanPpId).getOrThrow()
            }
        }
    }

    /**
     * Safe Admin diagnostic check against `{baseUrl}/api/verify-payment` (with 404/405 fallback)
     * using a harmless probe ID so Admin can verify HTTPS reachability and API key acceptance.
     */
    suspend fun testGatewayConnection(rawBaseUrl: String): PipraPayConnectionTestResult = withContext(Dispatchers.IO) {
        val urlResult = normalizeAndValidateBaseUrl(rawBaseUrl)
        if (urlResult.isFailure) {
            return@withContext PipraPayConnectionTestResult(
                success = false,
                summary = urlResult.exceptionOrNull()?.message ?: "Invalid PipraPay Base URL."
            )
        }
        val cleanBaseUrl = urlResult.getOrThrow()

        if (!isApiKeyConfigured()) {
            return@withContext PipraPayConnectionTestResult(
                success = false,
                summary = "Base URL ($cleanBaseUrl/api) is valid HTTPS, but PIPRAPAY_API_KEY is not configured in the AI Studio Secrets panel yet."
            )
        }

        runCatching {
            val probeBody = JSONObject().put("pp_id", "FYNPLAY_HEALTH_CHECK").toString()
            fun probe(path: String): Pair<Int, String> {
                val req = Request.Builder()
                    .url("$cleanBaseUrl$path")
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("mh-piprapay-api-key", sanitizeApiKey(apiKeyProvider()))
                    .post(probeBody.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    return resp.code to resp.body?.string().orEmpty()
                }
            }

            var (code, body) = probe(PipraPayDefaults.PATH_VERIFY_PAYMENT)
            if (code == 404 || code == 405) {
                val fallback = probe(PipraPayDefaults.PATH_VERIFY_PAYMENT_LEGACY)
                if (fallback.first != 404 && fallback.first != 405) {
                    code = fallback.first
                    body = fallback.second
                }
            }

            val msg = extractErrorMessage(body)
            val isInvalidKeyBody = body.contains("INVALID_API_KEY", ignoreCase = true) ||
                msg.contains("API key", ignoreCase = true)
            when {
                code == 401 || code == 403 || isInvalidKeyBody -> PipraPayConnectionTestResult(
                    success = false,
                    httpCode = code,
                    summary = "Connected to $cleanBaseUrl/api, but PipraPay rejected PIPRAPAY_API_KEY (HTTP $code). Copy the exact active Live API key from $cleanBaseUrl/admin into AI Studio Secrets without quotes or spaces."
                )
                code in 200..299 || code == 400 || code == 404 || code == 422 -> PipraPayConnectionTestResult(
                    success = true,
                    httpCode = code,
                    summary = "Connected to $cleanBaseUrl/api & API key accepted! (${msg.ifBlank { "HTTP $code" }})"
                )
                else -> PipraPayConnectionTestResult(
                    success = false,
                    httpCode = code,
                    summary = "Gateway returned HTTP $code: ${msg.ifBlank { "Unexpected server response" }}"
                )
            }
        }.getOrElse { err ->
            PipraPayConnectionTestResult(
                success = false,
                summary = "Connection failed to $cleanBaseUrl/api: ${err.localizedMessage ?: "Network error"}"
            )
        }
    }

    private fun requireConfiguredApiKey(): String {
        val key = sanitizeApiKey(apiKeyProvider())
        require(key.isNotEmpty() && key != PipraPayDefaults.API_KEY_PLACEHOLDER) {
            "PipraPay API Key is not configured yet. Add PIPRAPAY_API_KEY in the AI Studio Secrets panel."
        }
        return key
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Normalizes any pasted panel link (e.g. `https://payment.jtblion.top/admin` or `/api` or trailing `/`)
         * down to the clean HTTPS base origin (`https://payment.jtblion.top`).
         */
        fun normalizeAndValidateBaseUrl(rawUrl: String): Result<String> = runCatching {
            var cleaned = rawUrl.trim().trimEnd('/')
            if (cleaned.endsWith("/admin", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/admin".length).trimEnd('/')
            }
            if (cleaned.endsWith("/api", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/api".length).trimEnd('/')
            }
            val check = UpdateUrlValidator.validateHttpsUrl(cleaned, "PipraPay Base URL")
            require(check.isValid) { check.errorMessage ?: "Invalid PipraPay HTTPS Base URL." }
            check.normalizedUrl.trimEnd('/')
        }

        fun parseCreateChargeResponse(
            rawJson: String,
            orderId: String,
            requestedAmount: Double,
            cleanBaseUrl: String = PipraPayDefaults.DEFAULT_BASE_URL
        ): Result<PipraPayChargeResult> = runCatching {
            val root = JSONObject(rawJson.trim())
            val dataObj = root.optJSONObject("data")

            val statusFlag = root.opt("status")
            if (statusFlag is Boolean && !statusFlag) {
                throw IllegalStateException(
                    formatGatewayError(rawJson, 400, "PipraPay refused to create payment charge.")
                )
            }
            if (statusFlag is String && statusFlag.equals("error", ignoreCase = true)) {
                throw IllegalStateException(
                    formatGatewayError(rawJson, 400, "PipraPay returned an error status.")
                )
            }

            val rawCheckoutUrl = firstNonBlank(
                root.optString("pp_url", ""),
                root.optString("payment_url", ""),
                root.optString("checkout_url", ""),
                root.optString("url", ""),
                dataObj?.optString("pp_url", "").orEmpty(),
                dataObj?.optString("payment_url", "").orEmpty(),
                dataObj?.optString("url", "").orEmpty()
            )

            val ppId = firstNonBlank(
                root.optString("pp_id", ""),
                root.optString("invoice_id", ""),
                root.optString("transaction_id", ""),
                dataObj?.optString("pp_id", "").orEmpty(),
                dataObj?.optString("invoice_id", "").orEmpty(),
                extractPpIdFromUrl(rawCheckoutUrl)
            )
            require(ppId.isNotBlank()) { "PipraPay response did not include a transaction ID (pp_id)." }

            val checkoutUrl = when {
                rawCheckoutUrl.isBlank() -> {
                    val safeBase = cleanBaseUrl.trimEnd('/')
                    "$safeBase${PipraPayDefaults.PATH_CHECKOUT_REDIRECT}?pp_id=$ppId"
                }
                rawCheckoutUrl.startsWith("https://", ignoreCase = true) -> rawCheckoutUrl
                else -> throw IllegalArgumentException(
                    "PipraPay returned an insecure non-HTTPS checkout URL."
                )
            }
            require(checkoutUrl.startsWith("https://", ignoreCase = true)) {
                extractErrorMessage(rawJson).ifBlank { "PipraPay response did not include a valid HTTPS checkout URL (pp_url)." }
            }

            PipraPayChargeResult(
                ppId = ppId,
                checkoutUrl = checkoutUrl,
                orderId = orderId,
                requestedAmount = requestedAmount
            )
        }

        fun parseRefundPaymentResponse(
            rawJson: String,
            fallbackPpId: String
        ): Result<PipraPayRefundResult> = runCatching {
            val root = JSONObject(rawJson.trim())
            val dataObj = root.optJSONObject("data")
            val statusAny = root.opt("status")
            val statusStr = when (statusAny) {
                is Boolean -> if (statusAny) "refunded" else "failed"
                is String -> statusAny.trim().lowercase(Locale.US)
                null -> firstNonBlank(dataObj?.optString("status", "").orEmpty()).lowercase(Locale.US)
                else -> firstNonBlank(dataObj?.optString("status", "").orEmpty()).lowercase(Locale.US)
            }
            val ppId = firstNonBlank(
                root.optString("pp_id", ""),
                dataObj?.optString("pp_id", "").orEmpty(),
                fallbackPpId
            )
            val refunded = when {
                statusAny is Boolean -> statusAny
                statusStr in setOf("refunded", "success", "completed", "ok", "true") -> true
                else -> false
            }
            val msg = extractErrorMessage(rawJson).ifBlank {
                if (refunded) "Refund processed by PipraPay ($ppId)" else "PipraPay refund status: ${statusStr.ifBlank { "unknown" }}"
            }
            PipraPayRefundResult(
                ppId = ppId,
                refunded = refunded,
                status = statusStr.ifBlank { if (refunded) "refunded" else "unknown" },
                message = msg
            )
        }

        fun parseVerifyPaymentResponse(
            rawJson: String,
            fallbackPpId: String
        ): Result<PipraPayVerificationResult> = runCatching {
            val root = JSONObject(rawJson.trim())
            val dataObj = root.optJSONObject("data")

            // NOTE: many PipraPay responses use a boolean top-level `status` (API call OK) and put the
            // real payment state in data.status / payment_status. Never treat "true"/"false" as a payment state.
            fun paymentState(v: String?): String {
                val t = v?.trim().orEmpty()
                return if (t.equals("true", true) || t.equals("false", true) || t == "1" || t == "0") "" else t
            }
            val status = firstNonBlank(
                paymentState(dataObj?.optString("payment_status", "")),
                paymentState(root.optString("payment_status", "")),
                paymentState(dataObj?.optString("transaction_status", "")),
                paymentState(root.optString("transaction_status", "")),
                paymentState(dataObj?.optString("status", "")),
                paymentState(root.optString("status", ""))
            ).lowercase(Locale.US)

            val ppId = firstNonBlank(
                root.optString("pp_id", ""),
                dataObj?.optString("pp_id", "").orEmpty(),
                fallbackPpId
            )

            val rawAmount = firstNonBlank(
                dataObj?.optString("amount", "").orEmpty(),
                dataObj?.optString("total", "").orEmpty(),
                dataObj?.optString("paid_amount", "").orEmpty(),
                root.optString("amount", ""),
                root.optString("total", ""),
                root.optString("paid_amount", "")
            )
            val verifiedAmount = rawAmount.replace(",", "").toDoubleOrNull() ?: 0.0

            val paymentMethod = firstNonBlank(
                root.optString("payment_method", ""),
                root.optString("paymentMethod", ""),
                root.optString("method", ""),
                dataObj?.optString("payment_method", "").orEmpty(),
                dataObj?.optString("method", "").orEmpty(),
                "PipraPay"
            )

            val senderNumber = firstNonBlank(
                root.optString("sender_number", ""),
                root.optString("sender", ""),
                root.optString("customer_mobile", ""),
                dataObj?.optString("sender_number", "").orEmpty()
            )

            val trxId = firstNonBlank(
                root.optString("transaction_id", ""),
                root.optString("trx_id", ""),
                root.optString("trxId", ""),
                dataObj?.optString("transaction_id", "").orEmpty(),
                ppId
            )

            val paidAt = firstNonBlank(
                root.optString("date", ""),
                root.optString("updated_at", ""),
                dataObj?.optString("date", "").orEmpty()
            )

            val isCompleted = status in setOf(
                "completed", "complete", "paid", "success", "successful", "succeeded", "verified", "approved", "settled"
            )
            val message = extractErrorMessage(rawJson)

            PipraPayVerificationResult(
                ppId = ppId,
                status = status.ifBlank { "unknown" },
                isCompleted = isCompleted,
                verifiedAmount = verifiedAmount,
                paymentMethod = paymentMethod,
                senderNumber = senderNumber,
                transactionId = trxId,
                paidAt = paidAt,
                rawMessage = message
            )
        }

        fun extractPpIdFromUrl(url: String): String {
            val queryPart = url.substringAfter("?", "")
            if (queryPart.isNotBlank()) {
                queryPart.split("&").forEach { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0) {
                        val k = pair.substring(0, idx).lowercase(Locale.US)
                        val v = pair.substring(idx + 1).trim()
                        if ((k == "pp_id" || k == "invoice_id" || k == "payment_id") && v.isNotBlank()) {
                            return v
                        }
                    }
                }
            }
            val cleanPath = url.substringBefore("?").trimEnd('/')
            val lastSeg = cleanPath.substringAfterLast('/', "")
            return if (lastSeg.length >= 6 && !lastSeg.equals("pay", true) && !lastSeg.equals("checkout", true)) {
                lastSeg
            } else ""
        }

        fun sanitizeApiKey(raw: String): String {
            return raw.replace("\r", "")
                .replace("\n", "")
                .trim()
                .trim('"', '\'')
                .trim()
        }

        fun formatGatewayError(rawBody: String, httpCode: Int = 0, fallback: String): String {
            val extracted = extractErrorMessage(rawBody)
            val isInvalidKey = httpCode == 401 ||
                rawBody.contains("INVALID_API_KEY", ignoreCase = true) ||
                extracted.contains("INVALID_API_KEY", ignoreCase = true) ||
                extracted.contains("API key", ignoreCase = true)
            if (isInvalidKey) {
                return "Invalid PipraPay API Key: payment.jtblion.top rejected PIPRAPAY_API_KEY. Open payment.jtblion.top/admin -> API Settings, copy the exact active Live API Key, and paste it into AI Studio Secrets (PIPRAPAY_API_KEY) without quotes or spaces."
            }
            return extracted.ifBlank { fallback }
        }

        fun extractErrorMessage(rawJson: String): String {
            val trimmed = rawJson.trim()
            if (trimmed.isEmpty()) return ""
            return runCatching {
                val obj = JSONObject(trimmed)
                val nestedMsg = firstNonBlank(
                    obj.optString("message", ""),
                    obj.optString("error", ""),
                    obj.optJSONObject("data")?.optString("message", "").orEmpty(),
                    obj.optJSONObject("error")?.optString("message", "").orEmpty()
                )
                // Handle gateways that stringify a nested JSON error inside "message"
                if (nestedMsg.startsWith("{") && nestedMsg.endsWith("}")) {
                    val inner = runCatching { JSONObject(nestedMsg) }.getOrNull()
                    if (inner != null) {
                        return@runCatching firstNonBlank(
                            inner.optString("message", ""),
                            inner.optString("code", ""),
                            nestedMsg
                        )
                    }
                }
                val code = obj.optString("code", "").trim()
                if (nestedMsg.isNotBlank()) nestedMsg else code
            }.getOrDefault("")
        }

        private fun firstNonBlank(vararg values: String): String {
            for (v in values) {
                val trimmed = v.trim()
                if (trimmed.isNotEmpty() && !trimmed.equals("null", ignoreCase = true)) {
                    return trimmed
                }
            }
            return ""
        }
    }
}
