package com.example.ui.screens.games

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewAssetLoader
import com.example.data.games.BluetoothRole
import com.example.data.games.BluetoothStrikePacket
import com.example.data.games.FirestoreMultiplayerRepository
import com.example.data.games.MultiplayerRoomDoc
import com.example.data.games.StrikeArenaBluetoothManager
import kotlinx.coroutines.launch

/**
 * Fullscreen Landscape 2D Online, Bluetooth & Tournament Jetpack Shooter Screen for **FynPlay Strike Arena**.
 *
 * Bridges:
 * 1. Hardware-accelerated HTML5 2D Canvas Engine (`assets/strikearena/index.html`)
 * 2. Real Android Bluetooth RFCOMM 6-Player Custom Match Hub (`StrikeArenaBluetoothManager`)
 * 3. Real-Time 6-Player Online Cloud Room Sync (`FirestoreMultiplayerRepository`)
 * 4. Agora Live Multi-Account Voice Chat (`RECORD_AUDIO` runtime permission + WebRTC audio)
 * 5. Play & Earn Tournament & Practice Coin Rewards
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StrikeArenaScreen(
    soundOn: Boolean,
    isBengali: Boolean,
    customPlayerName: String = "",
    nameChangeCardCharges: Int = 0,
    onUseNameChangeCard: (String) -> Unit = {},
    onOpenArmoryShop: () -> Unit = {},
    activeOnlineRoom: MultiplayerRoomDoc? = null,
    multiplayerRepo: FirestoreMultiplayerRepository? = null,
    onOpenOnlineLobby: () -> Unit = {},
    onOpenTournamentLobby: () -> Unit = {},
    onLeaveOnlineRoom: () -> Unit = {},
    onAwardCoins: (Double, String) -> Unit,
    onBackToHub: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val btManager = remember { StrikeArenaBluetoothManager(context.applicationContext) }
    val btLobbyState by btManager.lobbyState.collectAsStateWithLifecycle()

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var showBluetoothModal by remember { mutableStateOf(false) }
    var showNameChangeDialog by remember { mutableStateOf(false) }

    val playerDisplayName = remember(customPlayerName, multiplayerRepo) {
        customPlayerName.trim().takeIf { it.isNotBlank() }
            ?: multiplayerRepo?.currentUserDisplayName()?.takeIf { it.isNotBlank() }
            ?: "Commando"
    }
    val playerUid = remember(multiplayerRepo) {
        multiplayerRepo?.currentUserUid()?.takeIf { it.isNotBlank() }
            ?: "local_${System.currentTimeMillis() % 10000}"
    }

    LaunchedEffect(playerDisplayName, nameChangeCardCharges, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val safeName = playerDisplayName.replace("\\", "\\\\").replace("'", "\\'")
        wv.post {
            wv.evaluateJavascript(
                "if(window.StrikeGameEngine && window.StrikeGameEngine.setPlayerNameFromHost) window.StrikeGameEngine.setPlayerNameFromHost('$safeName', $nameChangeCardCharges);",
                null
            )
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
            },
            onGoToGameShop = {
                onOpenArmoryShop()
            }
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        btManager.refreshPairedAndStatus(playerDisplayName)
    }

    // Lock screen to immersive landscape while inside FynPlay Strike Arena
    DisposableEffect(activity) {
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        val window = activity?.window
        val insetsController = if (window != null) {
            WindowCompat.getInsetsController(window, window.decorView)
        } else null
        insetsController?.apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        onDispose {
            btManager.shutdown()
            activity?.requestedOrientation = prevOrientation
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Forward incoming Bluetooth packets to the 2D JS Engine
    LaunchedEffect(btManager, webViewRef) {
        btManager.incomingPackets.collect { pkt ->
            val wv = webViewRef ?: return@collect
            val escaped = StrikeArenaBluetoothManager.encodePacket(pkt)
                .replace("\\", "\\\\")
                .replace("'", "\\'")
            wv.post {
                wv.evaluateJavascript(
                    "if(window.StrikeNetVoice) window.StrikeNetVoice.receivePacketFromHost('BLUETOOTH', '$escaped');",
                    null
                )
            }
        }
    }

    // Forward incoming Firestore 6-Player Online Room state updates to the 2D JS Engine
    LaunchedEffect(activeOnlineRoom?.statePayload, activeOnlineRoom?.moveCount, webViewRef) {
        val room = activeOnlineRoom ?: return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (room.statePayload.isNotBlank() && room.statePayload != "{}") {
            val escaped = room.statePayload
                .replace("\\", "\\\\")
                .replace("'", "\\'")
            wv.post {
                wv.evaluateJavascript(
                    "if(window.StrikeNetVoice) window.StrikeNetVoice.receivePacketFromHost('ONLINE', '$escaped');",
                    null
                )
            }
        }
    }

    BackHandler {
        if (showBluetoothModal) {
            showBluetoothModal = false
        } else {
            onBackToHub()
        }
    }

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    @Keep
    class StrikeArenaJsBridge {
        @JavascriptInterface
        fun exitToArena() {
            activity?.runOnUiThread {
                onBackToHub()
            }
        }

        @JavascriptInterface
        fun requestNameChange() {
            activity?.runOnUiThread {
                showNameChangeDialog = true
            }
        }

        @JavascriptInterface
        fun openArmoryShop() {
            activity?.runOnUiThread {
                onOpenArmoryShop()
            }
        }

        @JavascriptInterface
        fun requestMicPermission() {
            activity?.runOnUiThread {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }

        @JavascriptInterface
        fun openBluetoothSheet() {
            activity?.runOnUiThread {
                if (!btManager.hasRequiredPermissions()) {
                    btPermLauncher.launch(btManager.requiredPermissions())
                } else {
                    btManager.refreshPairedAndStatus(playerDisplayName)
                }
                showBluetoothModal = true
            }
        }

        @JavascriptInterface
        fun openOnlineRoomSheet() {
            activity?.runOnUiThread {
                onOpenOnlineLobby()
            }
        }

        @JavascriptInterface
        fun openTournamentSheet() {
            activity?.runOnUiThread {
                onOpenTournamentLobby()
            }
        }

        @JavascriptInterface
        fun sendBluetoothPacket(packetType: String, payloadJson: String) {
            btManager.sendPacket(
                BluetoothStrikePacket(
                    type = packetType,
                    senderId = playerUid,
                    senderName = playerDisplayName,
                    payloadJson = payloadJson
                )
            )
        }

        @JavascriptInterface
        fun sendOnlineState(stateJson: String) {
            val room = activeOnlineRoom ?: return
            val repo = multiplayerRepo ?: return
            scope.launch {
                repo.submitMove(
                    roomCode = room.roomCode,
                    nextStatePayload = stateJson.take(19000),
                    nextTurnUid = playerUid,
                    nextMoveCount = room.moveCount + 1,
                    lastMoveSummary = "$playerDisplayName active in 6P Strike Arena"
                )
            }
        }

        @JavascriptInterface
        fun onRankProgress(careerXp: Int, level: Int, title: String, careerKills: Int) {
            val rankedUp = StrikeRankStore.update(context, careerXp, careerKills)
            if (rankedUp) {
                activity?.runOnUiThread {
                    val r = StrikeRankStore.state.value.rank
                    android.widget.Toast.makeText(
                        context,
                        if (isBengali) "🎖️ পদোন্নতি! এখন আপনি ${r.title}" else "🎖️ Promoted to ${r.title}!",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun onMatchFinished(mode: String, isVictory: Boolean, kills: Int, score: Int) {
            activity?.runOnUiThread {
                val baseReward = if (isVictory) 35.0 else 10.0
                val killBonus = (kills.coerceAtLeast(0) * 4.0)
                val totalCoins = (baseReward + killBonus).coerceAtMost(250.0)
                onAwardCoins(
                    totalCoins,
                    "FynPlay Strike Arena ($mode) — ${if (isVictory) "Victory" else "Match"} ($kills Kills)"
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF020617))
            .testTag("strike_arena_fullscreen_box")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.parseColor("#020617"))
                    // Continuously animating WebGL/canvas: no extra offscreen layer copy each frame (smoother, less GPU)
                        setLayerType(View.LAYER_TYPE_NONE, null)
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
                    addJavascriptInterface(StrikeArenaJsBridge(), "AndroidStrike")

                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            request?.grant(request.resources)
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val url = request?.url ?: return null
                            return assetLoader.shouldInterceptRequest(url)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            val savedRank = StrikeRankStore.load(context)
                            val roomCode = activeOnlineRoom?.roomCode ?: "STRK6P"
                            val initialMode = if (activeOnlineRoom != null) "ONLINE" else "FFA"
                            val bootJs = """
                                window.__strikeBootConfig = {
                                  playerId: '${playerUid.replace("'", "")}',
                                  playerName: '${playerDisplayName.replace("'", "")}',
                                  nameChangeCards: $nameChangeCardCharges,
                                  roomCode: '$roomCode',
                                  mode: '$initialMode',
                                  soundOn: $soundOn,
                                  careerXp: ${savedRank.xp},
                                  careerKills: ${savedRank.kills}
                                };
                                if (window.StrikeGameEngine) {
                                  window.StrikeGameEngine.init(window.__strikeBootConfig);
                                }
                            """.trimIndent()
                            view?.evaluateJavascript(bootJs, null)
                        }
                    }

                    loadUrl("https://appassets.androidplatform.net/assets/strikearena/index.html")
                    webViewRef = this
                }
            },
            onRelease = { webView ->
                if (webViewRef === webView) webViewRef = null
                runCatching {
                    webView.stopLoading()
                    webView.removeJavascriptInterface("AndroidStrike")
                    webView.loadUrl("about:blank")
                    webView.clearHistory()
                    webView.destroy()
                }
            }
        )

        // Native 6-Player Bluetooth Custom Match Bottom Sheet
        if (showBluetoothModal) {
            ModalBottomSheet(
                onDismissRequest = { showBluetoothModal = false },
                containerColor = Color(0xFF0F172A),
                contentColor = Color.White
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.BluetoothConnected,
                                contentDescription = "Bluetooth 6-Player Custom Match",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBengali) "ব্লুটুথ ৬-প্লেয়ার কাস্টম ম্যাচ" else "Bluetooth 6-Player Custom Match",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                                Text(
                                    text = btLobbyState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF34D399)
                                )
                            }
                        }
                        IconButton(onClick = { showBluetoothModal = false }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Bluetooth Match Setup",
                                tint = Color(0xFF94A3B8)
                            )
                        }
                    }

                    // Permissions or Host / Scan Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!btLobbyState.hasPermissions) {
                            Button(
                                onClick = { btPermLauncher.launch(btManager.requiredPermissions()) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("strike_bt_grant_permission_btn")
                            ) {
                                Text("Grant Bluetooth Permission", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(
                                onClick = { btManager.startHostingRoom(playerDisplayName) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (btLobbyState.role == BluetoothRole.HOSTING) Color(0xFF059669) else Color(0xFF2563EB)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("strike_bt_host_room_btn")
                            ) {
                                Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (btLobbyState.role == BluetoothRole.HOSTING) {
                                        "Hosting (${1 + btLobbyState.connectedPeers.size}/6)"
                                    } else {
                                        "Host 6P Match"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(
                                onClick = { btManager.startDiscovery() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("strike_bt_scan_friends_btn")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (btLobbyState.isDiscovering) "Scanning..." else "Scan Friends",
                                    color = Color(0xFF38BDF8),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Connected & Nearby Paired Friends List
                    Text(
                        text = "Paired & Nearby Friends (Tap to Connect — Max 6 Players)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF94A3B8)
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(btLobbyState.discoveredDevices, key = { it.address }) { peer ->
                            Surface(
                                color = Color(0xFF1E293B),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (peer.isConnected) Color(0xFF10B981) else Color(0xFF334155),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        btManager.connectToHost(peer.address, playerDisplayName)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (peer.isConnected) Color(0xFF10B981) else Color(0xFF38BDF8)
                                                )
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = peer.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                            Text(
                                                text = peer.address,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF94A3B8)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (peer.isConnected) "CONNECTED" else "JOIN HOST",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (peer.isConnected) Color(0xFF34D399) else Color(0xFF38BDF8)
                                    )
                                }
                            }
                        }
                    }

                    // Launch 6-Player Bluetooth Match button
                    Button(
                        onClick = {
                            showBluetoothModal = false
                            webViewRef?.evaluateJavascript(
                                "if(window.StrikeGameEngine) window.StrikeGameEngine.setModeAndStart('BLUETOOTH');",
                                null
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("strike_bt_start_match_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF020617))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Launch Bluetooth 6-Player Squad Match",
                            color = Color(0xFF020617),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}
