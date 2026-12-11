package com.example.ui.screens.games

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewAssetLoader
import com.example.data.local.GameMatchResult
import com.example.ui.theme.MidnightBgMain
import com.example.ui.theme.MidnightBorderDefault
import com.example.ui.theme.MidnightCardSurface
import com.example.ui.theme.MidnightGold
import com.example.ui.theme.MidnightPrimaryBlue
import com.example.ui.theme.MidnightTextPrimary
import com.example.data.games.RoomEmojiReactionDoc
import com.example.ui.theme.MidnightTextSecondary
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.UUID

class WarLandWebBridge(
    private val getOnRecordMatch: () -> (outcome: GameMatchResult, score: Int, vsBot: Boolean, botAccuracy: Int) -> Unit,
    private val getOnExit: () -> () -> Unit,
    private val getOnProgress: () -> (Int) -> Unit,
    private val getOnReady: () -> () -> Unit,
    private val getOnError: () -> (String) -> Unit,
    private val getOnRequestMicPermission: () -> () -> Unit,
    private val getOnRefreshVoiceToken: () -> () -> Unit,
    private val getOnVoiceSecondsConsumed: () -> (Int) -> Unit,
    private val getOnPlayerEmote: () -> (String, String) -> Unit,
    private val getOnRequestNameChange: () -> () -> Unit = { {} }
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onMatchResult(kills: Int, rank: Int, coins: Double) {
        val outcome = if (rank == 1) GameMatchResult.WIN else GameMatchResult.LOSS
        val score = (kills * 100) + if (rank == 1) 500 else ((30 - rank).coerceAtLeast(1) * 10)
        mainHandler.post {
            getOnRecordMatch().invoke(outcome, score, true, 85)
        }
    }

    @JavascriptInterface
    fun exitToArena() {
        mainHandler.post {
            getOnExit().invoke()
        }
    }

    @JavascriptInterface
    fun onLoadProgress(percent: Int) {
        mainHandler.post {
            getOnProgress().invoke(percent.coerceIn(0, 100))
        }
    }

    @JavascriptInterface
    fun onGameReady() {
        mainHandler.post {
            getOnReady().invoke()
        }
    }

    @JavascriptInterface
    fun onGameError(message: String) {
        mainHandler.post {
            getOnError().invoke(message)
        }
    }

    @JavascriptInterface
    fun requestMicPermission() {
        mainHandler.post {
            getOnRequestMicPermission().invoke()
        }
    }

    @JavascriptInterface
    fun refreshVoiceAuthToken() {
        mainHandler.post {
            getOnRefreshVoiceToken().invoke()
        }
    }

    @JavascriptInterface
    fun onVoiceSecondsConsumed(deltaSeconds: Int) {
        if (deltaSeconds <= 0) return
        mainHandler.post {
            getOnVoiceSecondsConsumed().invoke(deltaSeconds)
        }
    }

    @JavascriptInterface
    fun onPlayerEmote(emoteId: String, firestoreEmoji: String) {
        val safeEmoji = firestoreEmoji.trim().ifBlank { "👏" }
        mainHandler.post {
            getOnPlayerEmote().invoke(emoteId.trim(), safeEmoji)
        }
    }

    @JavascriptInterface
    fun requestNameChange() {
        mainHandler.post {
            getOnRequestNameChange().invoke()
        }
    }
}

private fun mimeTypeForAssetPath(path: String): String? {
    val lower = path.lowercase()
    return when {
        lower.endsWith(".glb") -> "model/gltf-binary"
        lower.endsWith(".gltf") -> "model/gltf+json"
        lower.endsWith(".bin") -> "application/octet-stream"
        lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
        lower.endsWith(".css") -> "text/css"
        lower.endsWith(".html") -> "text/html"
        lower.endsWith(".json") -> "application/json"
        lower.endsWith(".png") -> "image/png"
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
        lower.endsWith(".webp") -> "image/webp"
        lower.endsWith(".ktx2") -> "image/ktx2"
        lower.endsWith(".svg") -> "image/svg+xml"
        lower.endsWith(".wasm") -> "application/wasm"
        lower.endsWith(".mp3") -> "audio/mpeg"
        lower.endsWith(".ogg") -> "audio/ogg"
        lower.endsWith(".wav") -> "audio/wav"
        else -> null
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WarLandScreen(
    playerDisplayName: String = "Warrior_Pro",
    equippedCharSkin: String = "war_char_commando",
    equippedGunSkin: String = "war_gun_dragon_ak",
    mode: String = "TOURNAMENT",
    voiceSecondsRemaining: Int = 0,
    equippedVoicePackLabel: String = "",
    equippedVoicePackGlyph: String = "",
    nameChangeCardCharges: Int = 0,
    isBengali: Boolean = false,
    onlineRoomCode: String? = null,
    localUid: String? = null,
    onlineEmojiReactions: List<RoomEmojiReactionDoc> = emptyList(),
    onSendOnlineEmoji: (String) -> Unit = {},
    onConsumeVoiceSeconds: (Int) -> Unit = {},
    onUseNameChangeCard: (String) -> Unit = {},
    onOpenArmoryShop: () -> Unit = {},
    onRecordMatch: (outcome: GameMatchResult, score: Int, vsBot: Boolean, botAccuracy: Int) -> Unit = { _, _, _, _ -> },
    onExit: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context as? Activity
    val currentOnRecordMatch by rememberUpdatedState(onRecordMatch)
    val currentOnExit by rememberUpdatedState(onExit)
    val currentOnConsumeVoiceSeconds by rememberUpdatedState(onConsumeVoiceSeconds)
    val currentOnSendOnlineEmoji by rememberUpdatedState(onSendOnlineEmoji)
    val currentVoiceSeconds by rememberUpdatedState(voiceSecondsRemaining)
    val currentVoicePackLabel by rememberUpdatedState(equippedVoicePackLabel)
    val currentVoicePackGlyph by rememberUpdatedState(equippedVoicePackGlyph)

    var loadPercent by remember { mutableIntStateOf(12) }
    var isGameReady by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pendingWebAudioPermission by remember { mutableStateOf<PermissionRequest?>(null) }
    var lastForwardedReactionId by remember(onlineRoomCode) { mutableStateOf<String?>(null) }
    var showNameChangeDialog by remember { mutableStateOf(false) }

    val cleanRoomCode = onlineRoomCode?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
    val matchSessionId = remember(reloadNonce, cleanRoomCode) {
        cleanRoomCode?.let { "room_$it" } ?: "wl_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    }
    val squadSessionId = remember(reloadNonce, cleanRoomCode) {
        cleanRoomCode?.let { "sq_$it" } ?: "sq_alpha"
    }
    val functionsBaseUrl = "https://us-central1-gen-lang-client-0974217234.cloudfunctions.net"

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun pushVoiceSessionContextToWeb(view: WebView?, forceRefreshToken: Boolean = false) {
        val targetView = view ?: return
        val micGranted = hasRecordAudioPermission()
        val firebaseUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        val pushJson: (String) -> Unit = { idToken ->
            val payload = JSONObject().apply {
                put("uid", firebaseUser?.uid ?: "local_${matchSessionId.takeLast(6)}")
                put("displayName", playerDisplayName)
                put("matchId", matchSessionId)
                put("squadId", squadSessionId)
                put("mode", mode)
                put("idToken", idToken)
                put("authenticated", firebaseUser != null && idToken.isNotBlank())
                put("functionsBaseUrl", functionsBaseUrl)
                put("micGranted", micGranted)
                put("voiceSecondsRemaining", currentVoiceSeconds.coerceAtLeast(0))
                put("voicePackLabel", currentVoicePackLabel)
                put("voicePackGlyph", currentVoicePackGlyph)
            }
            val escaped = JSONObject.quote(payload.toString())
            targetView.post {
                targetView.evaluateJavascript(
                    "if(window.setVoiceSessionContext) window.setVoiceSessionContext($escaped);",
                    null
                )
            }
        }
        if (firebaseUser != null) {
            firebaseUser.getIdToken(forceRefreshToken)
                .addOnSuccessListener { res -> pushJson(res.token.orEmpty()) }
                .addOnFailureListener { pushJson("") }
        } else {
            pushJson("")
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingWebAudioPermission
        pendingWebAudioPermission = null
        if (pending != null) {
            runCatching {
                if (granted) {
                    pending.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                } else {
                    pending.deny()
                }
            }
        }
        webViewRef?.let { wv ->
            wv.evaluateJavascript(
                "if(window.onAndroidMicPermissionResult) window.onAndroidMicPermissionResult($granted);",
                null
            )
            pushVoiceSessionContextToWeb(wv, forceRefreshToken = false)
        }
    }

    // Push updated Voice Pack balance & equipped pack metadata into WarLand WebView whenever wallet changes
    LaunchedEffect(voiceSecondsRemaining, equippedVoicePackLabel, equippedVoicePackGlyph, webViewRef) {
        webViewRef?.let { wv ->
            val quotedLabel = JSONObject.quote(equippedVoicePackLabel)
            val quotedGlyph = JSONObject.quote(equippedVoicePackGlyph)
            wv.evaluateJavascript(
                "if(window.setVoicePackState) window.setVoicePackState(${voiceSecondsRemaining.coerceAtLeast(0)}, $quotedLabel, $quotedGlyph); " +
                    "else if(window.setVoicePackSeconds) window.setVoicePackSeconds(${voiceSecondsRemaining.coerceAtLeast(0)});",
                null
            )
        }
    }

    // Push updated player display name into WarLand WebView whenever renamed
    LaunchedEffect(playerDisplayName, webViewRef) {
        val cleanName = playerDisplayName.replace("'", "").replace("\\", "")
        val cleanSkin = equippedCharSkin.replace("'", "")
        val cleanGun = equippedGunSkin.replace("'", "")
        webViewRef?.evaluateJavascript(
            "if(window.setPlayerData) window.setPlayerData('$cleanName', '', '$cleanSkin', '$cleanGun');",
            null
        )
    }

    // Forward incoming real-time Firestore online player emotes/emojis straight into the 3D WebView!
    LaunchedEffect(onlineEmojiReactions, webViewRef, localUid) {
        val wv = webViewRef ?: return@LaunchedEffect
        val newest = onlineEmojiReactions.firstOrNull() ?: return@LaunchedEffect
        if (newest.id == lastForwardedReactionId) return@LaunchedEffect

        val isInitialLoad = lastForwardedReactionId == null
        lastForwardedReactionId = newest.id
        val ageMs = System.currentTimeMillis() - newest.createdAtMillis
        if (isInitialLoad && (ageMs < 0L || ageMs > 10_000L)) return@LaunchedEffect

        val effectiveLocalUid = localUid ?: runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        val isFromSelf = !effectiveLocalUid.isNullOrBlank() && newest.senderUid == effectiveLocalUid

        val payload = JSONObject().apply {
            put("id", newest.id)
            put("senderUid", newest.senderUid)
            put("senderName", newest.senderName.ifBlank { "Online Player" })
            put("emoteId", newest.emoji)
            put("emoji", newest.emoji)
            put("glyph", newest.emoji)
            put("isSelf", isFromSelf)
            put("timestamp", newest.createdAtMillis)
        }
        val quoted = JSONObject.quote(payload.toString())
        wv.post {
            wv.evaluateJavascript(
                "if(window.onRemotePlayerEmote) window.onRemotePlayerEmote($quoted);",
                null
            )
        }
    }

    // Safety fallback & landscape viewport sync after orientation lock
    LaunchedEffect(reloadNonce) {
        isGameReady = false
        errorMessage = null
        loadPercent = 12
        delay(350L)
        webViewRef?.evaluateJavascript("window.dispatchEvent(new Event('resize'));", null)
        delay(650L)
        webViewRef?.evaluateJavascript("window.dispatchEvent(new Event('resize'));", null)
        delay(7500L)
        if (!isGameReady && errorMessage == null) {
            isGameReady = true
        }
    }

    // Lock to Landscape mode and hide system bars cleanly without destroying MainActivity
    DisposableEffect(Unit) {
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        activity?.window?.let { window ->
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            activity?.requestedOrientation = originalOrientation
            activity?.window?.let { window ->
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Pause / resume WebView properly with Android Activity lifecycle to avoid GPU leaks & lag
    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    wv.onPause()
                    wv.pauseTimers()
                }
                Lifecycle.Event.ON_RESUME -> {
                    wv.resumeTimers()
                    wv.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        webViewRef?.evaluateJavascript(
            "if(window.warLandVoice) window.warLandVoice.leaveMatch('BACK_EXIT');",
            null
        )
        currentOnExit()
    }

    fun createWarLandBridge(): WarLandWebBridge {
        return WarLandWebBridge(
            getOnRecordMatch = { currentOnRecordMatch },
            getOnExit = {
                {
                    webViewRef?.evaluateJavascript(
                        "if(window.warLandVoice) window.warLandVoice.leaveMatch('EXIT');",
                        null
                    )
                    currentOnExit()
                }
            },
            getOnProgress = { { pct -> loadPercent = maxOf(loadPercent, pct) } },
            getOnReady = { { loadPercent = 100; isGameReady = true } },
            getOnError = { { msg -> errorMessage = msg } },
            getOnRequestMicPermission = {
                {
                    if (hasRecordAudioPermission()) {
                        webViewRef?.evaluateJavascript(
                            "if(window.onAndroidMicPermissionResult) window.onAndroidMicPermissionResult(true);",
                            null
                        )
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            },
            getOnRefreshVoiceToken = {
                {
                    val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
                    if (user != null) {
                        user.getIdToken(true)
                            .addOnSuccessListener { res ->
                                val tok = JSONObject.quote(res.token.orEmpty())
                                webViewRef?.post {
                                    webViewRef?.evaluateJavascript(
                                        "if(window.onAndroidAuthTokenRefreshed) window.onAndroidAuthTokenRefreshed($tok);",
                                        null
                                    )
                                }
                            }
                            .addOnFailureListener {
                                webViewRef?.post {
                                    webViewRef?.evaluateJavascript(
                                        "if(window.onAndroidAuthTokenRefreshed) window.onAndroidAuthTokenRefreshed('');",
                                        null
                                    )
                                }
                            }
                    } else {
                        webViewRef?.evaluateJavascript(
                            "if(window.onAndroidAuthTokenRefreshed) window.onAndroidAuthTokenRefreshed('');",
                            null
                        )
                    }
                }
            },
            getOnVoiceSecondsConsumed = { currentOnConsumeVoiceSeconds },
            getOnPlayerEmote = {
                { _, firestoreEmoji ->
                    currentOnSendOnlineEmoji(firestoreEmoji)
                }
            },
            getOnRequestNameChange = {
                {
                    showNameChangeDialog = true
                }
            }
        )
    }

    val safeMode = remember(mode) { mode.trim().uppercase().ifBlank { "TOURNAMENT" } }
    val targetUrl = remember(safeMode, reloadNonce) {
        "https://appassets.androidplatform.net/assets/warland/index.html?mode=$safeMode&v=$reloadNonce"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightBgMain)
    ) {
        key(reloadNonce) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("warland_webview"),
                factory = { ctx ->
                    val assetLoader = WebViewAssetLoader.Builder()
                        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                        .build()

                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(0xFF0B1220.toInt())
                        // Continuously animating WebGL/canvas: no extra offscreen layer copy each frame (smoother, less GPU)
                        setLayerType(View.LAYER_TYPE_NONE, null)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                        }

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            cacheMode = WebSettings.LOAD_DEFAULT
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            setSupportZoom(false)
                            builtInZoomControls = false
                            displayZoomControls = false
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                consoleMessage?.let {
                                    if (it.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                        Log.e("WarLandWebGL", "${it.message()} (${it.sourceId()}:${it.lineNumber()})")
                                    }
                                }
                                return true
                            }

                            override fun onPermissionRequest(request: PermissionRequest?) {
                                val req = request ?: return
                                val wantsAudio = req.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                                if (!wantsAudio) {
                                    req.deny()
                                    return
                                }
                                if (hasRecordAudioPermission()) {
                                    req.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                                } else {
                                    pendingWebAudioPermission?.deny()
                                    pendingWebAudioPermission = req
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val uri = request?.url ?: return null
                                val response = assetLoader.shouldInterceptRequest(uri)
                                if (response == null) {
                                    if (uri.host == "appassets.androidplatform.net") {
                                        Log.w("WarLandAssets", "Missing local bundle asset: $uri")
                                    }
                                    return null
                                }
                                val explicitMime = mimeTypeForAssetPath(uri.path.orEmpty())
                                if (explicitMime != null && (response.mimeType.isNullOrBlank() || response.mimeType == "application/octet-stream")) {
                                    response.mimeType = explicitMime
                                }
                                val headers = (response.responseHeaders?.toMutableMap() ?: mutableMapOf())
                                headers["Access-Control-Allow-Origin"] = "*"
                                response.responseHeaders = headers
                                return response
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                loadPercent = maxOf(loadPercent, 35)
                                val cleanName = playerDisplayName.replace("'", "").replace("\\", "")
                                val cleanSkin = equippedCharSkin.replace("'", "")
                                val cleanGun = equippedGunSkin.replace("'", "")
                                view?.evaluateJavascript(
                                    "if(window.setPlayerData) window.setPlayerData('$cleanName', '', '$cleanSkin', '$cleanGun'); window.dispatchEvent(new Event('resize'));",
                                    null
                                )
                                pushVoiceSessionContextToWeb(view, forceRefreshToken = false)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    errorMessage = error?.description?.toString() ?: "Failed to load War Land engine"
                                }
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                val crashed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() else null
                                Log.e("WarLandWebGL", "Renderer process gone (didCrash=$crashed)")
                                if (webViewRef === view) {
                                    webViewRef = null
                                }
                                view?.let { deadView ->
                                    runCatching {
                                        (deadView.parent as? ViewGroup)?.removeView(deadView)
                                        deadView.destroy()
                                    }
                                }
                                errorMessage = "3D graphics renderer restarted due to low device memory. Tap Retry to launch War Land."
                                return true
                            }
                        }

                        addJavascriptInterface(createWarLandBridge(), "AndroidBridge")
                        // Set tag BEFORE loadUrl so Compose update{} does not trigger a duplicate concurrent load!
                        tag = targetUrl
                        loadUrl(targetUrl)
                        webViewRef = this
                    }
                },
                update = { webView ->
                    if (webView.tag != targetUrl) {
                        webView.tag = targetUrl
                        webView.loadUrl(targetUrl)
                    }
                },
                onRelease = { webView ->
                    if (webViewRef === webView) {
                        webViewRef = null
                    }
                    runCatching {
                        webView.evaluateJavascript(
                            "if(window.warLandVoice) window.warLandVoice.leaveMatch('RELEASE');",
                            null
                        )
                        webView.stopLoading()
                        webView.removeJavascriptInterface("AndroidBridge")
                        webView.loadUrl("about:blank")
                        webView.clearHistory()
                        webView.destroy()
                    }
                }
            )
        }

        // Native Midnight Royal Boot Overlay (auto-fades once 3D engine is live)
        AnimatedVisibility(
            visible = !isGameReady && errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(MidnightBgMain, Color(0xFF111C2E), MidnightBgMain)
                        )
                    )
                    .safeDrawingPadding()
                    .padding(20.dp)
            ) {
                // Guaranteed Exit Pill so the user is never stuck during loading
                OutlinedButton(
                    onClick = { currentOnExit() },
                    border = BorderStroke(1.dp, MidnightBorderDefault),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MidnightTextPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag("warland_loading_exit_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Exit War Land", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Exit", fontWeight = FontWeight.Bold)
                }

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MidnightCardSurface,
                    border = BorderStroke(1.dp, MidnightGold.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.SportsEsports,
                            contentDescription = null,
                            tint = MidnightGold,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "WAR LAND 3D",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MidnightTextPrimary
                        )
                        Text(
                            text = "Initializing Battle Royale Arena & 3D Assets... $loadPercent%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MidnightTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        LinearProgressIndicator(
                            progress = { loadPercent / 100f },
                            color = MidnightPrimaryBlue,
                            trackColor = Color(0xFF22334D),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                }
            }
        }

        // Graceful WebGL Error / Recovery Overlay
        if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MidnightBgMain.copy(alpha = 0.96f))
                    .safeDrawingPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MidnightCardSurface,
                    border = BorderStroke(1.dp, MidnightBorderDefault),
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "War Land 3D",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MidnightTextPrimary
                        )
                        Text(
                            text = errorMessage ?: "Unable to initialize 3D WebGL view.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MidnightTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { currentOnExit() },
                                border = BorderStroke(1.dp, MidnightBorderDefault),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MidnightTextPrimary)
                            ) {
                                Text("Back to Arena")
                            }
                            Button(
                                onClick = { reloadNonce++ },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MidnightPrimaryBlue,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        if (showNameChangeDialog) {
            UniversalNameChangeDialog(
                currentName = playerDisplayName,
                cardCharges = nameChangeCardCharges,
                isBn = isBengali,
                onDismiss = { showNameChangeDialog = false },
                onConfirmChangeName = { newName ->
                    onUseNameChangeCard(newName)
                    val clean = newName.replace("'", "").replace("\\", "")
                    val cleanSkin = equippedCharSkin.replace("'", "")
                    val cleanGun = equippedGunSkin.replace("'", "")
                    webViewRef?.evaluateJavascript(
                        "if(window.setPlayerData) window.setPlayerData('$clean', '', '$cleanSkin', '$cleanGun');",
                        null
                    )
                },
                onGoToGameShop = {
                    onOpenArmoryShop()
                }
            )
        }
    }
}
