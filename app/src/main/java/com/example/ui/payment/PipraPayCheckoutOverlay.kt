package com.example.ui.payment

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.payment.piprapay.PipraPayApiClient
import com.example.payment.piprapay.PipraPayDefaults
import com.example.payment.piprapay.PipraPayDepositUiState
import com.example.payment.piprapay.PipraPayUiPhase

/**
 * Full-screen In-App PipraPay Checkout WebView with automatic return URL interception,
 * live verification progress, celebratory Instant Credit receipt, and error recovery.
 */
@Composable
fun PipraPayCheckoutOverlay(
    uiState: PipraPayDepositUiState,
    onRedirectSuccess: (returnedPpId: String?) -> Unit,
    onCheckoutCancelled: () -> Unit,
    onManualVerifyNow: (ppId: String) -> Unit,
    onDismissResult: () -> Unit
) {
    when (uiState.phase) {
        PipraPayUiPhase.CHECKOUT_OPEN -> {
            val session = uiState.activeSession ?: return
            PipraPayWebViewScreen(
                checkoutUrl = session.checkoutUrl,
                ppId = session.ppId,
                amount = session.requestedAmount,
                selectedMethod = session.selectedMethod,
                onRedirectSuccess = onRedirectSuccess,
                onCheckoutCancelled = onCheckoutCancelled,
                onManualVerify = { onManualVerifyNow(session.ppId) }
            )
        }
        PipraPayUiPhase.VERIFYING -> {
            BackHandler(enabled = true) {}
            PipraPayStatusModal(
                icon = null,
                title = "Verifying Payment...",
                subtitle = uiState.statusMessage.ifBlank {
                    "Confirming your transaction directly with PipraPay. Your Tournament Wallet will be credited automatically."
                },
                accentColor = MaterialTheme.colorScheme.primary,
                showSpinner = true,
                primaryLabel = null,
                onPrimaryClick = {},
                secondaryLabel = null,
                onSecondaryClick = {}
            )
        }
        PipraPayUiPhase.CREDITED -> {
            BackHandler(enabled = true) { onDismissResult() }
            PipraPayStatusModal(
                icon = Icons.Default.CheckCircle,
                title = "Deposit Credited Instantly!",
                subtitle = "৳${uiState.creditedAmount.toInt()} has been added to your Tournament Wallet via ${uiState.creditedMethod.ifBlank { "PipraPay" }}.\nRef: ${uiState.creditedPpId}",
                accentColor = Color(0xFF16A34A),
                showSpinner = false,
                primaryLabel = "Done",
                onPrimaryClick = onDismissResult,
                secondaryLabel = null,
                onSecondaryClick = {}
            )
        }
        PipraPayUiPhase.FAILED,
        PipraPayUiPhase.CANCELLED -> {
            val pendingPpId = uiState.pendingSession?.ppId ?: uiState.activeSession?.ppId
            val isCancelled = uiState.phase == PipraPayUiPhase.CANCELLED
            BackHandler(enabled = true) { onDismissResult() }
            PipraPayStatusModal(
                icon = Icons.Default.ErrorOutline,
                title = if (isCancelled) "Payment Not Completed" else "Verification Notice",
                subtitle = uiState.errorMessage ?: uiState.statusMessage.ifBlank {
                    "If you already sent the money in bKash/Nagad/Rocket, tap Verify Payment Again to check status and claim instantly."
                },
                accentColor = if (isCancelled) Color(0xFFD97706) else MaterialTheme.colorScheme.error,
                showSpinner = false,
                primaryLabel = if (!pendingPpId.isNullOrBlank()) "Verify Payment Again" else "Close",
                onPrimaryClick = {
                    if (!pendingPpId.isNullOrBlank()) onManualVerifyNow(pendingPpId) else onDismissResult()
                },
                secondaryLabel = if (!pendingPpId.isNullOrBlank()) "Close for Now" else null,
                onSecondaryClick = onDismissResult
            )
        }
        else -> Unit
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PipraPayWebViewScreen(
    checkoutUrl: String,
    ppId: String,
    amount: Double,
    selectedMethod: String,
    onRedirectSuccess: (returnedPpId: String?) -> Unit,
    onCheckoutCancelled: () -> Unit,
    onManualVerify: () -> Unit
) {
    var loadProgress by remember { mutableIntStateOf(15) }
    var currentHost by remember { mutableStateOf(Uri.parse(checkoutUrl).host ?: "PipraPay") }
    var showCloseGuard by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var redirectHandled by remember(ppId) { mutableStateOf(false) }

    BackHandler(enabled = true) {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            showCloseGuard = true
        }
    }

    if (showCloseGuard) {
        AlertDialog(
            onDismissRequest = { showCloseGuard = false },
            title = { Text("Leave PipraPay Checkout?", fontWeight = FontWeight.Bold) },
            text = {
                Text("If you already completed the payment, tap 'Verify Payment' now to credit your wallet immediately.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCloseGuard = false
                        onManualVerify()
                    },
                    modifier = Modifier.testTag("piprapay_guard_verify_btn")
                ) {
                    Text("Verify Payment")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCloseGuard = false
                        onCheckoutCancelled()
                    },
                    modifier = Modifier.testTag("piprapay_guard_cancel_btn")
                ) {
                    Text("Cancel Checkout")
                }
            }
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .testTag("piprapay_checkout_webview_root"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Secure Checkout Header Bar
            Surface(
                color = Color(0xFF0F172A),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { showCloseGuard = true },
                        modifier = Modifier.testTag("piprapay_webview_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close Checkout", tint = Color.White)
                    }

                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "HTTPS Secured",
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append("PipraPay")
                                if (selectedMethod.isNotBlank()) {
                                    append(" • ")
                                    append(selectedMethod)
                                }
                                append(" • ৳${amount.toInt()}")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentHost,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(
                        onClick = onManualVerify,
                        modifier = Modifier.testTag("piprapay_webview_verify_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Verify", color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }

            // Hardened In-App Checkout WebView
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .navigationBarsPadding(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            allowFileAccess = false
                            allowContentAccess = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            setSupportMultipleWindows(false)
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            private fun inspectNavigation(url: String?): Boolean {
                                val target = url?.trim().orEmpty()
                                if (target.isEmpty()) return false

                                // Intercept PipraPay return success URL automatically
                                if (target.startsWith(PipraPayDefaults.REDIRECT_SUCCESS_URL, ignoreCase = true) ||
                                    target.contains("fynplay.app.local/piprapay/success", ignoreCase = true)
                                ) {
                                    if (!redirectHandled) {
                                        redirectHandled = true
                                        val returnedId = PipraPayApiClient.extractPpIdFromUrl(target)
                                            .ifBlank { ppId }
                                        onRedirectSuccess(returnedId)
                                    }
                                    return true
                                }

                                // Intercept PipraPay cancel URL automatically
                                if (target.startsWith(PipraPayDefaults.REDIRECT_CANCEL_URL, ignoreCase = true) ||
                                    target.contains("fynplay.app.local/piprapay/cancel", ignoreCase = true)
                                ) {
                                    if (!redirectHandled) {
                                        redirectHandled = true
                                        onCheckoutCancelled()
                                    }
                                    return true
                                }

                                // bKash / Nagad / Rocket / UPI app hand-off: open the wallet app instead of
                                // silently swallowing the link (that used to freeze the checkout).
                                val lowerTarget = target.lowercase()
                                val isAppLink = lowerTarget.startsWith("intent:") ||
                                    lowerTarget.startsWith("bkash:") || lowerTarget.startsWith("nagad:") ||
                                    lowerTarget.startsWith("rocket:") || lowerTarget.startsWith("dbbl") ||
                                    lowerTarget.startsWith("upi:") || lowerTarget.startsWith("tel:")
                                if (isAppLink) {
                                    val ctx = webViewRef?.context
                                    if (ctx != null) {
                                        runCatching {
                                            val intent = if (lowerTarget.startsWith("intent:")) {
                                                android.content.Intent.parseUri(target, android.content.Intent.URI_INTENT_SCHEME).apply {
                                                    addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                                                    component = null
                                                    selector = null
                                                }
                                            } else {
                                                android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(target))
                                            }
                                            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            ctx.startActivity(intent)
                                        }.onFailure {
                                            // App not installed: fall back to the https fallback URL if the intent has one
                                            val fallback = runCatching {
                                                android.content.Intent.parseUri(target, android.content.Intent.URI_INTENT_SCHEME)
                                                    .getStringExtra("browser_fallback_url")
                                            }.getOrNull()
                                            if (!fallback.isNullOrBlank() && fallback.startsWith("https://")) {
                                                webViewRef?.loadUrl(fallback)
                                            }
                                        }
                                    }
                                    return true
                                }

                                // Block any other non-HTTPS scheme inside checkout for WebView security
                                if (!target.startsWith("https://", ignoreCase = true)) {
                                    return true
                                }

                                Uri.parse(target).host?.let { currentHost = it }
                                return false
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = inspectNavigation(request?.url?.toString())

                            @Deprecated("Deprecated in Java")
                            @Suppress("DEPRECATION")
                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                                inspectNavigation(url)

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                if (inspectNavigation(url)) {
                                    view?.stopLoading()
                                }
                            }
                        }

                        loadUrl(checkoutUrl)
                    }
                }
            )
        }
    }
}

@Composable
private fun PipraPayStatusModal(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String,
    subtitle: String,
    accentColor: Color,
    showSpinner: Boolean,
    primaryLabel: String?,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String?,
    onSecondaryClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xCC050814))
            .safeDrawingPadding()
            .padding(24.dp)
            .testTag("piprapay_status_modal"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (showSpinner) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            color = accentColor,
                            strokeWidth = 3.dp
                        )
                    } else if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = accentColor,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (!primaryLabel.isNullOrBlank()) {
                    Button(
                        onClick = onPrimaryClick,
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("piprapay_status_primary_btn")
                    ) {
                        if (primaryLabel.contains("Verify")) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(primaryLabel, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                if (!secondaryLabel.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onSecondaryClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("piprapay_status_secondary_btn")
                    ) {
                        Text(secondaryLabel, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
