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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.data.local.GameMatchResult
import com.example.domain.games.PlayArmoryCatalog
import kotlinx.coroutines.launch

/**
 * Fullscreen Landscape 3D WebGL Highway Combat Car Racing Screen (**Apex Fury 3D**).
 *
 * Bridges:
 * 1. Three.js WebGL 3D Winding Highway Engine (`assets/carracing/index.html`)
 * 2. Real Game Shop Car Chassis, Mounted Guns & Rocket Launchers
 * 3. Persistent Car Durability (0-100% HP) & Coin-Based Pit Garage Repair Flow
 * 4. Max 6-Player Bluetooth Custom Match & Online Cloud Room Sync + Agora Voice Chat
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CarRacingScreen(
    soundOn: Boolean,
    isBengali: Boolean,
    customPlayerName: String = "",
    nameChangeCardCharges: Int = 0,
    carBodyId: String = PlayArmoryCatalog.CAR_BODY_INTERCEPTOR,
    carGunId: String = PlayArmoryCatalog.CAR_GUN_NONE,
    carLauncherId: String = PlayArmoryCatalog.CAR_LAUNCHER_NONE,
    carHpPercent: Int = 100,
    gameCoins: Double = 0.0,
    ownedArmoryIds: Set<String> = emptySet(),
    initialBotAccuracy: Int = 55,
    isTournamentMode: Boolean = false,
    activeOnlineRoom: MultiplayerRoomDoc? = null,
    multiplayerRepo: FirestoreMultiplayerRepository? = null,
    onUseNameChangeCard: (String) -> Unit = {},
    onOpenArmoryShop: () -> Unit = {},
    onBuyArmoryItem: (String) -> Unit = {},
    onEquipArmoryItem: (String) -> Unit = {},
    onOpenOnlineLobby: () -> Unit = {},
    onOpenTournamentLobby: () -> Unit = {},
    onSaveCarHp: (Int) -> Unit = {},
    onRepairCarWithCoins: ((Boolean, String) -> Unit) -> Unit = { _ -> },
    onAwardLiveCoins: (coins: Int, reason: String) -> Unit = { _, _ -> },
    onRecordMatch: (outcome: GameMatchResult, score: Int, vsBot: Boolean, accuracy: Int) -> Unit = { _, _, _, _ -> },
    onBackToHub: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    val btManager = remember { StrikeArenaBluetoothManager(context.applicationContext) }
    val btLobbyState by btManager.lobbyState.collectAsStateWithLifecycle()

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var tiltSteeringActive by remember { mutableStateOf(false) }
    var showBluetoothModal by remember { mutableStateOf(false) }
    var showNameChangeDialog by remember { mutableStateOf(false) }
    var showRepairDialog by remember { mutableStateOf(false) }
    var repairStatusMsg by remember { mutableStateOf<String?>(null) }

    val playerDisplayName = remember(customPlayerName, multiplayerRepo) {
        customPlayerName.trim().takeIf { it.isNotBlank() }
            ?: multiplayerRepo?.currentUserDisplayName()?.takeIf { it.isNotBlank() }
            ?: "ApexRacer"
    }
    val playerUid = remember(multiplayerRepo) {
        multiplayerRepo?.currentUserUid()?.takeIf { it.isNotBlank() }
            ?: "racer_${System.currentTimeMillis() % 10000}"
    }

    // Keep JS engine loadout synced whenever Shop purchases, Repair, or Name change happen
    val latestOwnedArmoryIds by rememberUpdatedState(ownedArmoryIds)
    val latestBuyArmoryItem by rememberUpdatedState(onBuyArmoryItem)
    val latestEquipArmoryItem by rememberUpdatedState(onEquipArmoryItem)
    val ownedCsv = remember(ownedArmoryIds) {
        (ownedArmoryIds + PlayArmoryCatalog.CAR_BODY_INTERCEPTOR).joinToString(",")
    }
    LaunchedEffect(
        playerDisplayName,
        nameChangeCardCharges,
        carBodyId,
        carGunId,
        carLauncherId,
        carHpPercent,
        gameCoins,
        ownedCsv,
        webViewRef
    ) {
        val wv = webViewRef ?: return@LaunchedEffect
        val safeName = playerDisplayName.replace("\\", "\\\\").replace("'", "\\'")
        val safeOwned = ownedCsv.replace("\\", "\\\\").replace("'", "\\'")
        val js = """
            if (window.CarRacingEngine && window.CarRacingEngine.updateHostLoadout) {
              window.CarRacingEngine.updateHostLoadout({
                playerName: '$safeName',
                nameChangeCards: $nameChangeCardCharges,
                carBodyId: '$carBodyId',
                carGunId: '$carGunId',
                carLauncherId: '$carLauncherId',
                carHpPercent: $carHpPercent,
                gameCoins: $gameCoins,
                ownedArmoryCsv: '$safeOwned'
              });
            }
        """.trimIndent()
        wv.post { wv.evaluateJavascript(js, null) }
    }

    if (showNameChangeDialog) {
        UniversalNameChangeDialog(
            currentName = playerDisplayName,
            cardCharges = nameChangeCardCharges,
            isBn = isBengali,
            onDismiss = { showNameChangeDialog = false },
            onConfirmChangeName = onUseNameChangeCard,
            onGoToGameShop = onOpenArmoryShop
        )
    }

    // Native Pit Garage Coin-Based Car Repair Modal
    if (showRepairDialog) {
        val repairCost = PlayArmoryCatalog.carRepairCostCoins(carHpPercent)
        val canAfford = gameCoins >= repairCost
        AlertDialog(
            onDismissRequest = {
                showRepairDialog = false
                repairStatusMsg = null
            },
            containerColor = Color(0xFF0F172A),
            titleContentColor = Color(0xFFFDE68A),
            textContentColor = Color(0xFFE2E8F0),
            icon = {
                Icon(
                    imageVector = Icons.Default.Build,
                    contentDescription = null,
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(34.dp)
                )
            },
            title = {
                Text(
                    text = if (isBengali) "🔧 গাড়ি মেরামত (Pit Repair)" else "🔧 Pit Garage Car Repair",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isBengali) {
                            "রেসে ধাক্কা বা রকেট আক্রমণে আপনার গাড়ির HP কমে গেছে। পুনরায় ফুল স্পিডে রেস করতে কয়েন দিয়ে মেরামত করুন।"
                        } else {
                            "Highway collisions & combat damaged your chassis. Spend Game Coins to restore your vehicle to 100% HP before racing."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF1E293B),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Vehicle HP", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(
                                    "$carHpPercent% → 100%",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp,
                                    color = if (carHpPercent <= 25) Color(0xFFF87171) else Color(0xFFFBBF24)
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (carHpPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = if (carHpPercent <= 25) Color(0xFFEF4444) else Color(0xFFF59E0B),
                                trackColor = Color(0xFF334155),
                                strokeCap = StrokeCap.Round
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isBengali) "মেরামত খরচ:" else "Repair Cost:",
                                    fontSize = 12.sp,
                                    color = Color(0xFF94A3B8)
                                )
                                Text(
                                    text = if (repairCost <= 0.0) "100% Full" else "🪙 ${repairCost.toInt()} Coins",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    color = Color(0xFFFDE68A)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isBengali) "আপনার গেম কয়েন:" else "Your Game Coins:",
                                    fontSize = 12.sp,
                                    color = Color(0xFF94A3B8)
                                )
                                Text(
                                    text = "🪙 ${gameCoins.toInt()} Coins",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    color = if (canAfford) Color(0xFF4ADE80) else Color(0xFFF87171)
                                )
                            }
                        }
                    }

                    repairStatusMsg?.let { msg ->
                        Text(
                            text = msg,
                            color = Color(0xFFFCA5A5),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                if (repairCost > 0.0 && canAfford) {
                    Button(
                        onClick = {
                            onRepairCarWithCoins { ok, msg ->
                                if (ok) {
                                    showRepairDialog = false
                                    repairStatusMsg = null
                                } else {
                                    repairStatusMsg = msg
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFF59E0B),
                            contentColor = Color(0xFF090D16)
                        ),
                        modifier = Modifier.testTag("car_repair_confirm_btn")
                    ) {
                        Text(
                            if (isBengali) "🪙 ${repairCost.toInt()} কয়েনে মেরামত করুন" else "Repair Now (🪙 ${repairCost.toInt()})",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                } else if (repairCost > 0.0) {
                    Button(
                        onClick = {
                            showRepairDialog = false
                            onOpenArmoryShop()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                    ) {
                        Icon(Icons.Default.ShoppingBag, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBengali) "গেম ওয়ালেট / শপ দেখুন" else "Earn Coins / Open Shop", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRepairDialog = false
                    repairStatusMsg = null
                }) {
                    Text(if (isBengali) "বন্ধ করুন" else "Close", color = Color(0xFF94A3B8))
                }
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

    LaunchedEffect(btManager, webViewRef) {
        btManager.incomingPackets.collect { pkt ->
            val wv = webViewRef ?: return@collect
            val escaped = StrikeArenaBluetoothManager.encodePacket(pkt)
                .replace("\\", "\\\\")
                .replace("'", "\\'")
            wv.post {
                wv.evaluateJavascript(
                    "if(window.RacingBridge) window.RacingBridge.receivePacketFromHost('BLUETOOTH', '$escaped');",
                    null
                )
            }
        }
    }

    LaunchedEffect(activeOnlineRoom?.statePayload, activeOnlineRoom?.moveCount, webViewRef) {
        val room = activeOnlineRoom ?: return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (room.statePayload.isNotBlank() && room.statePayload != "{}") {
            val escaped = room.statePayload
                .replace("\\", "\\\\")
                .replace("'", "\\'")
            wv.post {
                wv.evaluateJavascript(
                    "if(window.RacingBridge) window.RacingBridge.receivePacketFromHost('ONLINE', '$escaped');",
                    null
                )
            }
        }
    }

    // Native tilt steering feed: Android gravity sensor -> roll angle (deg) -> JS.
    // Far more reliable than WebView deviceorientation (works on every Android WebView build,
    // respects landscape / reverse-landscape and is low-pass filtered for smooth steering).
    DisposableEffect(tiltSteeringActive, webViewRef) {
        val wv = webViewRef
        val sm = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY)
            ?: sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        if (!tiltSteeringActive || wv == null || sm == null || sensor == null) {
            onDispose { }
        } else {
            var filtered = Float.NaN
            var lastPush = 0L
            val listener = object : android.hardware.SensorEventListener {
                override fun onSensorChanged(event: android.hardware.SensorEvent) {
                    val gx = event.values[0]
                    val gy = event.values[1]
                    val gz = event.values[2]
                    val g = kotlin.math.sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.1f)
                    @Suppress("DEPRECATION")
                    val rotation = activity?.windowManager?.defaultDisplay?.rotation ?: android.view.Surface.ROTATION_90
                    // Project gravity onto the *screen's* right axis
                    val screenX = when (rotation) {
                        android.view.Surface.ROTATION_90 -> -gy
                        android.view.Surface.ROTATION_270 -> gy
                        android.view.Surface.ROTATION_180 -> -gx
                        else -> gx
                    }
                    val rollDeg = Math.toDegrees(kotlin.math.asin((-screenX / g).coerceIn(-1f, 1f).toDouble())).toFloat()
                    filtered = if (filtered.isNaN()) rollDeg else filtered + (rollDeg - filtered) * 0.35f
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastPush >= 33L) {
                        lastPush = now
                        val v = String.format(java.util.Locale.US, "%.2f", filtered)
                        wv.post {
                            wv.evaluateJavascript(
                                "if(window.CarRacingEngine&&window.CarRacingEngine.setNativeTilt)window.CarRacingEngine.setNativeTilt($v);",
                                null
                            )
                        }
                    }
                }

                override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) = Unit
            }
            sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_GAME)
            onDispose { sm.unregisterListener(listener) }
        }
    }

    BackHandler {
        when {
            showRepairDialog -> showRepairDialog = false
            showBluetoothModal -> showBluetoothModal = false
            else -> onBackToHub()
        }
    }

    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    @Keep
    class CarRacingJsBridge {
        @JavascriptInterface
        fun setTiltSteeringActive(active: Boolean) {
            activity?.runOnUiThread { tiltSteeringActive = active }
        }

        @JavascriptInterface
        fun exitToArena() {
            activity?.runOnUiThread { onBackToHub() }
        }

        @JavascriptInterface
        fun requestNameChange() {
            activity?.runOnUiThread { showNameChangeDialog = true }
        }

        @JavascriptInterface
        fun openArmoryShop() {
            activity?.runOnUiThread { onOpenArmoryShop() }
        }

        @JavascriptInterface
        fun buyOrEquipGarageItem(itemId: String) {
            activity?.runOnUiThread {
                val item = PlayArmoryCatalog.itemById(itemId) ?: return@runOnUiThread
                if (item.id in latestOwnedArmoryIds || item.priceGameCoins <= 0.0) {
                    latestEquipArmoryItem(itemId)
                } else {
                    latestBuyArmoryItem(itemId)
                }
            }
        }

        @JavascriptInterface
        fun requestRepairCar() {
            activity?.runOnUiThread { showRepairDialog = true }
        }

        @JavascriptInterface
        fun onCarDamaged(hpPercent: Int) {
            activity?.runOnUiThread {
                onSaveCarHp(hpPercent.coerceIn(0, 100))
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
            activity?.runOnUiThread { onOpenOnlineLobby() }
        }

        @JavascriptInterface
        fun openTournamentSheet() {
            activity?.runOnUiThread { onOpenTournamentLobby() }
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
                    lastMoveSummary = "$playerDisplayName racing in 6P Session #${room.sessionNumber}"
                )
            }
        }

        @JavascriptInterface
        fun earnMatchCoins(coins: Int, reason: String) {
            activity?.runOnUiThread {
                if (coins > 0) {
                    onAwardLiveCoins(coins.coerceIn(1, 200), reason.take(60))
                }
            }
        }

        @JavascriptInterface
        fun onMatchFinished(mode: String, rank: Int, kills: Int, finalHp: Int, score: Int) {
            activity?.runOnUiThread {
                onSaveCarHp(finalHp.coerceIn(0, 100))
                val outcome = when {
                    rank == 1 -> GameMatchResult.WIN
                    rank <= 3 && finalHp > 0 -> GameMatchResult.DRAW
                    else -> GameMatchResult.LOSS
                }
                val vsBot = mode == "AI"
                onRecordMatch(outcome, score.coerceAtLeast(50), vsBot, initialBotAccuracy)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060913))
            .testTag("car_racing_fullscreen_box")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.parseColor("#060913"))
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
                    addJavascriptInterface(CarRacingJsBridge(), "AndroidRacing")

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
                            val roomCode = activeOnlineRoom?.roomCode ?: "APEX6P"
                            val initialMode = when {
                                activeOnlineRoom != null -> "ONLINE"
                                isTournamentMode -> "TOURNAMENT"
                                else -> "AI"
                            }
                            val safeName = playerDisplayName.replace("\\", "\\\\").replace("'", "\\'")
                            val safeOwned = ownedCsv.replace("\\", "\\\\").replace("'", "\\'")
                            val bootJs = """
                                if (window.CarRacingEngine) {
                                  window.CarRacingEngine.init({
                                    playerId: '${playerUid.replace("'", "")}',
                                    playerName: '$safeName',
                                    nameChangeCards: $nameChangeCardCharges,
                                    roomCode: '$roomCode',
                                    mode: '$initialMode',
                                    botAccuracy: $initialBotAccuracy,
                                    soundOn: $soundOn,
                                    carBodyId: '$carBodyId',
                                    carGunId: '$carGunId',
                                    carLauncherId: '$carLauncherId',
                                    carHpPercent: $carHpPercent,
                                    gameCoins: $gameCoins,
                                    ownedArmoryCsv: '$safeOwned'
                                  });
                                }
                            """.trimIndent()
                            view?.evaluateJavascript(bootJs, null)
                        }
                    }

                    loadUrl("https://appassets.androidplatform.net/assets/carracing/index.html")
                    webViewRef = this
                }
            },
            onRelease = { webView ->
                if (webViewRef === webView) webViewRef = null
                runCatching {
                    webView.stopLoading()
                    webView.removeJavascriptInterface("AndroidRacing")
                    webView.loadUrl("about:blank")
                    webView.clearHistory()
                    webView.destroy()
                }
            }
        )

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
                                contentDescription = "Bluetooth 6-Player Racing Squad",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isBengali) "ব্লুটুথ ৬-প্লেয়ার কার রেসিং" else "Bluetooth 6-Player Combat Race",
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
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!btLobbyState.hasPermissions) {
                            Button(
                                onClick = { btPermLauncher.launch(btManager.requiredPermissions()) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Grant Bluetooth Permission", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(
                                onClick = { btManager.startHostingRoom(playerDisplayName) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (btLobbyState.role == BluetoothRole.HOSTING) Color(0xFF059669) else Color(0xFF2563EB)
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (btLobbyState.role == BluetoothRole.HOSTING) {
                                        "Hosting (${1 + btLobbyState.connectedPeers.size}/6)"
                                    } else {
                                        "Host 6P Race"
                                    },
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = { btManager.startDiscovery() },
                                modifier = Modifier.weight(1f)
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

                    Text(
                        text = "Paired & Nearby Racers (Max 6 Players / Session)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF94A3B8)
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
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
                                                .background(if (peer.isConnected) Color(0xFF10B981) else Color(0xFF38BDF8))
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(peer.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Color.White)
                                            Text(peer.address, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                        }
                                    }
                                    Text(
                                        text = if (peer.isConnected) "CONNECTED" else "JOIN RACE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (peer.isConnected) Color(0xFF34D399) else Color(0xFF38BDF8)
                                    )
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            showBluetoothModal = false
                            webViewRef?.evaluateJavascript(
                                "if(window.CarRacingEngine) window.CarRacingEngine.startRace('BLUETOOTH');",
                                null
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("car_bt_start_race_btn")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF020617))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start 6P Bluetooth Highway Race", color = Color(0xFF020617), fontWeight = FontWeight.ExtraBold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}
