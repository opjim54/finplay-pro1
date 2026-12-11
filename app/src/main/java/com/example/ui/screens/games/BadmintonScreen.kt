package com.example.ui.screens.games

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.Keep
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import com.example.data.games.MultiplayerRoomDoc
import com.example.data.games.RoomEmojiReactionDoc
import com.example.data.local.GameMatchResult
import org.json.JSONArray
import org.json.JSONObject

/** Room game types used by FinPlay Badminton Pro (singles rooms hold 2 players, doubles rooms 4). */
object BadmintonRoomTypes {
    const val SINGLES = "BADMINTON"
    const val DOUBLES = "BADMINTON_DOUBLES"
    fun isBadminton(gameType: String?): Boolean = gameType == SINGLES || gameType == DOUBLES
}

/**
 * Fullscreen landscape **FinPlay Badminton Pro** (Three.js WebGL, `assets/badminton/index.html`).
 *
 * The WebView runs the whole game (rules engine, shuttle physics, AI, animation, HUD, career,
 * practice). This screen bridges it to the existing FinPlay systems:
 *  - player identity / display name / name-change cards
 *  - Firestore multiplayer rooms (event-based synchronisation, see `bm_net.js`)
 *  - Agora voice chat through the shared [UniversalGameCommsStrip] (backend-issued tokens)
 *  - tournament hub / entry-fee tiers / arena leaderboard
 *  - match settlement through [onRecordMatch] (coins, tournament wallet, leaderboard)
 *
 * Online results that fail peer verification are reported as unverified and are NOT settled.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BadmintonScreen(
    soundOn: Boolean,
    isBengali: Boolean,
    playerName: String,
    localUid: String?,
    photoUrl: String? = null,
    gameCoins: Double = 0.0,
    launchMode: String = "LOBBY",            // LOBBY | BOT | TOURNAMENT
    botAccuracy: Int = 65,
    entryFee: Double = 0.0,
    preferredFormat: String = "",
    activeOnlineRoom: MultiplayerRoomDoc? = null,
    onlineEmojiReactions: List<RoomEmojiReactionDoc> = emptyList(),
    voiceSecondsRemaining: Int = 0,
    equippedVoicePackLabel: String = "",
    equippedVoicePackGlyph: String = "",
    nameChangeCardCharges: Int = 0,
    onConsumeVoiceSeconds: (Int) -> Unit = {},
    onUseNameChangeCard: (String) -> Unit = {},
    onQuickMatch: (gameType: String, format: String) -> Unit = { _, _ -> },
    onCreatePrivateRoom: (gameType: String, format: String) -> Unit = { _, _ -> },
    onJoinRoom: (String) -> Unit = {},
    onLeaveOnlineRoom: () -> Unit = {},
    onOpenTournamentHub: () -> Unit = {},
    onOpenTierLobby: () -> Unit = {},
    onOpenLeaderboard: () -> Unit = {},
    onOpenVoiceShop: () -> Unit = {},
    onSubmitOnlineMove: (String, String, String, Int, String, String, Boolean) -> Unit = { _, _, _, _, _, _, _ -> },
    onSendOnlineEmoji: (String) -> Unit = {},
    onRecordMatch: (outcome: GameMatchResult, score: Int, vsBot: Boolean, accuracy: Int) -> Unit = { _, _, _, _ -> },
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showNameChangeDialog by remember { mutableStateOf(false) }
    var showVoicePanel by remember { mutableStateOf(false) }
    var lastSentAt by remember { mutableLongStateOf(0L) }
    var lastSentMove by remember { mutableIntStateOf(-1) }
    var reportedFinish by remember(activeOnlineRoom?.roomCode) { mutableStateOf(false) }

    val latestRoom by rememberUpdatedState(activeOnlineRoom)
    val latestSubmit by rememberUpdatedState(onSubmitOnlineMove)
    val latestRecord by rememberUpdatedState(onRecordMatch)
    val latestExit by rememberUpdatedState(onExit)
    val latestQuick by rememberUpdatedState(onQuickMatch)
    val latestCreate by rememberUpdatedState(onCreatePrivateRoom)
    val latestJoin by rememberUpdatedState(onJoinRoom)
    val latestLeave by rememberUpdatedState(onLeaveOnlineRoom)
    val latestHub by rememberUpdatedState(onOpenTournamentHub)
    val latestTier by rememberUpdatedState(onOpenTierLobby)
    val latestBoard by rememberUpdatedState(onOpenLeaderboard)
    val latestEmoji by rememberUpdatedState(onSendOnlineEmoji)

    fun jsString(s: String): String = JSONObject.quote(s).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

    fun roomJson(room: MultiplayerRoomDoc): JSONObject {
        val discipline = if (room.gameType == BadmintonRoomTypes.DOUBLES) "doubles" else "singles"
        val names = JSONArray()
        room.memberUids.forEachIndexed { i, _ ->
            names.put(
                when (i) {
                    0 -> room.hostName.ifBlank { "Host" }
                    1 -> room.guestName.ifBlank { "Player 2" }
                    else -> "Player ${i + 1}"
                }
            )
        }
        return JSONObject().apply {
            put("roomCode", room.roomCode)
            put("localUid", localUid.orEmpty())
            put("hostUid", room.hostUid)
            put("memberUids", JSONArray(room.memberUids))
            put("names", names)
            put("discipline", discipline)
            put("format", preferredFormat)
            put("status", room.status)
            put("statePayload", room.statePayload)
            put("moveCount", room.moveCount)
            put("entryFee", room.entryFee)
            put("winnerUid", room.winnerUid)
            put("ranked", room.publicRoom)
        }
    }

    fun evalJs(js: String) {
        val wv = webViewRef ?: return
        wv.post { runCatching { wv.evaluateJavascript(js, null) } }
    }

    if (showNameChangeDialog) {
        UniversalNameChangeDialog(
            currentName = playerName,
            cardCharges = nameChangeCardCharges,
            isBn = isBengali,
            onDismiss = { showNameChangeDialog = false },
            onConfirmChangeName = onUseNameChangeCard,
            onGoToGameShop = onOpenVoiceShop
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Landscape + immersive while the game is open
    DisposableEffect(activity) {
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val window = activity?.window
        val insets = if (window != null) WindowCompat.getInsetsController(window, window.decorView) else null
        insets?.apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose {
            activity?.requestedOrientation = prevOrientation
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Keep the JS lobby in sync with wallet / profile changes
    LaunchedEffect(playerName, gameCoins, webViewRef) {
        val obj = JSONObject().put("name", playerName).put("coins", gameCoins)
        evalJs("window.BadmintonApp && BadmintonApp.updateHost($obj);")
    }

    // Forward every room change (state payload, members, status) to the game
    LaunchedEffect(
        activeOnlineRoom?.statePayload,
        activeOnlineRoom?.moveCount,
        activeOnlineRoom?.status,
        activeOnlineRoom?.memberUids?.size,
        webViewRef
    ) {
        val room = activeOnlineRoom ?: return@LaunchedEffect
        if (lastSentMove >= 0 && room.moveCount >= lastSentMove && lastSentAt > 0L) {
            val rtt = (SystemClock.elapsedRealtime() - lastSentAt).coerceIn(1L, 10_000L)
            lastSentAt = 0L
            evalJs("window.BadmintonApp && BadmintonApp.onSendAck($rtt);")
        }
        evalJs("window.BadmintonApp && BadmintonApp.onRoomUpdate(${roomJson(room)});")
    }

    // Quick-chat messages from the shared room reactions channel
    LaunchedEffect(onlineEmojiReactions.firstOrNull()?.id) {
        val r = onlineEmojiReactions.firstOrNull() ?: return@LaunchedEffect
        if (r.senderUid == localUid) return@LaunchedEffect
        evalJs("window.BadmintonApp && BadmintonApp.onQuickChat(${jsString(r.senderName)}, ${jsString(r.emoji)});")
    }

    BackHandler {
        when {
            showVoicePanel -> showVoicePanel = false
            webViewRef != null -> evalJs("window.BadmintonApp ? BadmintonApp.onBack() : (window.AndroidBadminton && AndroidBadminton.exitToArena());")
            else -> onExit()
        }
    }

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    @Keep
    class BadmintonJsBridge {
        @JavascriptInterface
        fun exitToArena() { activity?.runOnUiThread { latestExit() } }

        @JavascriptInterface
        fun requestNameChange() { activity?.runOnUiThread { showNameChangeDialog = true } }

        @JavascriptInterface
        fun quickMatch(discipline: String, format: String) {
            val type = if (discipline == "doubles") BadmintonRoomTypes.DOUBLES else BadmintonRoomTypes.SINGLES
            activity?.runOnUiThread { latestQuick(type, format) }
        }

        @JavascriptInterface
        fun createPrivateRoom(discipline: String, format: String) {
            val type = if (discipline == "doubles") BadmintonRoomTypes.DOUBLES else BadmintonRoomTypes.SINGLES
            activity?.runOnUiThread { latestCreate(type, format) }
        }

        @JavascriptInterface
        fun joinRoom(code: String) {
            val clean = code.filter(Char::isLetterOrDigit).uppercase().take(6)
            if (clean.length == 6) activity?.runOnUiThread { latestJoin(clean) }
        }

        @JavascriptInterface
        fun leaveOnlineRoom() { activity?.runOnUiThread { latestLeave() } }

        @JavascriptInterface
        fun inviteFriends(code: String) {
            activity?.runOnUiThread {
                val text = if (isBengali) {
                    "FynPlay Badminton Pro-তে আমার সাথে খেলো! রুম কোড: $code"
                } else {
                    "Play FynPlay Badminton Pro with me! Room code: $code"
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                runCatching { context.startActivity(Intent.createChooser(send, "Invite friends")) }
            }
        }

        @JavascriptInterface
        fun openTournamentLobby() { activity?.runOnUiThread { latestHub() } }

        @JavascriptInterface
        fun openTierLobby() { activity?.runOnUiThread { latestTier() } }

        @JavascriptInterface
        fun openLeaderboard() { activity?.runOnUiThread { latestBoard() } }

        @JavascriptInterface
        fun toggleVoicePanel() { activity?.runOnUiThread { showVoicePanel = !showVoicePanel } }

        @JavascriptInterface
        fun requestMicPermission() {
            activity?.runOnUiThread {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (!granted) micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        @JavascriptInterface
        fun sendQuickChat(text: String) { activity?.runOnUiThread { latestEmoji(text.take(24)) } }

        /**
         * Publishes one gameplay event to the shared room document. Score is never sent as an
         * authority — clients rebuild it from the verified rally history.
         */
        @JavascriptInterface
        fun sendOnlineState(payloadJson: String, nextTurnUid: String, finished: Boolean, winnerUid: String, summary: String, jsMoveCount: Int) {
            activity?.runOnUiThread {
                val room = latestRoom ?: return@runOnUiThread
                if (payloadJson.length > 19_500) {
                    Log.w("Badminton", "state payload too large: ${payloadJson.length}")
                    return@runOnUiThread
                }
                val members = room.memberUids
                val turn = nextTurnUid.takeIf { it in members } ?: localUid?.takeIf { it in members } ?: room.hostUid
                val winner = winnerUid.takeIf { it.isBlank() || it in members }.orEmpty()
                val nextMove = maxOf(jsMoveCount, room.moveCount + 1)
                lastSentAt = SystemClock.elapsedRealtime()
                lastSentMove = nextMove
                latestSubmit(room.roomCode, payloadJson, turn, nextMove, summary.take(180), winner, finished)
            }
        }

        /** Final result from the game. Unverified online results are not settled. */
        @JavascriptInterface
        fun onMatchFinished(resultJson: String) {
            activity?.runOnUiThread {
                val r = runCatching { JSONObject(resultJson) }.getOrNull() ?: return@runOnUiThread
                val online = latestRoom != null
                if (online && reportedFinish) return@runOnUiThread
                val verified = r.optBoolean("verified", true)
                if (online && !verified) {
                    Log.w("Badminton", "Online result failed verification — not settled")
                    return@runOnUiThread
                }
                val outcome = when (r.optString("outcome")) {
                    "WIN" -> GameMatchResult.WIN
                    "DRAW" -> GameMatchResult.DRAW
                    else -> GameMatchResult.LOSS
                }
                val score = r.optInt("score", 50).coerceIn(0, 5000)
                val vsBot = r.optBoolean("vsBot", !online)
                reportedFinish = true
                latestRecord(outcome, score, vsBot, botAccuracy)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050B18))
            .testTag("badminton_fullscreen_box")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize().testTag("badminton_webview"),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(android.graphics.Color.parseColor("#050B18"))
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                    }
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mediaPlaybackRequiresUserGesture = false
                        allowFileAccess = false
                        allowContentAccess = false
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        cacheMode = WebSettings.LOAD_DEFAULT
                    }
                    addJavascriptInterface(BadmintonJsBridge(), "AndroidBadminton")
                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            val req = request ?: return
                            // only microphone capture is ever needed (optional voice)
                            val wanted = req.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }.toTypedArray()
                            if (wanted.isNotEmpty()) req.grant(wanted) else req.deny()
                        }

                        override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                            if (msg?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                Log.e("BadmintonWebGL", "${msg.message()} (${msg.sourceId()}:${msg.lineNumber()})")
                            }
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            val url = request?.url ?: return null
                            return assetLoader.shouldInterceptRequest(url)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            val cfg = JSONObject().apply {
                                put("uid", localUid ?: "local")
                                put("name", playerName)
                                put("coins", gameCoins)
                                put("isBn", isBengali)
                                put("soundOn", soundOn)
                                put("photoUrl", photoUrl.orEmpty())
                                put("mode", if (entryFee > 0.0) "TOURNAMENT" else launchMode)
                                put("botAccuracy", botAccuracy)
                                put("entryFee", entryFee)
                                put("format", preferredFormat)
                                latestRoom?.let { put("room", roomJson(it)) }
                            }
                            view?.evaluateJavascript("window.BadmintonApp && BadmintonApp.init($cfg);", null)
                        }

                        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                            Log.e("BadmintonWebGL", "Renderer gone (crash=${detail?.didCrash()})")
                            if (webViewRef === view) webViewRef = null
                            activity?.runOnUiThread { latestExit() }
                            return true
                        }
                    }
                    loadUrl("https://appassets.androidplatform.net/assets/badminton/index.html")
                    webViewRef = this
                }
            },
            onRelease = { webView ->
                if (webViewRef === webView) webViewRef = null
                runCatching {
                    webView.stopLoading()
                    webView.removeJavascriptInterface("AndroidBadminton")
                    webView.loadUrl("about:blank")
                    webView.clearHistory()
                    webView.destroy()
                }
            }
        )

        // Optional voice chat (existing FynPlay Agora integration with backend-issued tokens)
        if (showVoicePanel && activeOnlineRoom != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
            ) {
                UniversalGameCommsStrip(
                    gameId = activeOnlineRoom.gameType,
                    matchId = activeOnlineRoom.roomCode,
                    isOnlineMatch = true,
                    localUid = localUid,
                    localDisplayName = playerName,
                    voiceSecondsRemaining = voiceSecondsRemaining,
                    equippedVoicePackName = equippedVoicePackLabel.ifBlank { null },
                    equippedVoicePackGlyph = equippedVoicePackGlyph.ifBlank { null },
                    onlineEmojiReactions = onlineEmojiReactions,
                    isBn = isBengali,
                    onConsumeVoiceSeconds = onConsumeVoiceSeconds,
                    onSendOnlineEmoji = onSendOnlineEmoji,
                    onOpenVoiceShop = onOpenVoiceShop,
                    nameChangeCardCharges = nameChangeCardCharges,
                    onUseNameChangeCard = onUseNameChangeCard
                )
            }
        }
    }
}
