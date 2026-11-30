package com.example.ui.screens.games

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import com.example.data.games.RoomEmojiReactionDoc
import com.example.domain.games.PlayArmoryCatalog
import com.example.ui.theme.LocalMidnightRoyalColors
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

val UNIVERSAL_GAME_EMOJIS = listOf("😀", "😂", "🔥", "👏", "😎", "😡", "😭", "🎉", "👑", "💪", "❤️", "👍")

private data class FloatingEmojiBanner(
    val id: String,
    val senderName: String,
    val emoji: String,
    val isFromSelf: Boolean
)

private class UniversalVoiceJsBridge(
    private val onEvent: (JSONObject) -> Unit,
    private val onConsumedSec: (Int) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onVoiceEvent(rawJson: String) {
        mainHandler.post {
            runCatching { JSONObject(rawJson) }.onSuccess(onEvent)
        }
    }

    @JavascriptInterface
    fun onVoiceSecondsConsumed(deltaSec: Int) {
        if (deltaSec <= 0) return
        mainHandler.post {
            onConsumedSec(deltaSec)
        }
    }
}

@Composable
fun UniversalNameChangeDialog(
    currentName: String,
    cardCharges: Int,
    isBn: Boolean,
    onDismiss: () -> Unit,
    onConfirmChangeName: (String) -> Unit,
    onGoToGameShop: () -> Unit
) {
    val royal = LocalMidnightRoyalColors.current
    var draftName by remember(currentName) { mutableStateOf(currentName) }
    var localError by remember { mutableStateOf<String?>(null) }

    if (cardCharges <= 0) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = if (isBn) "🏷️ Name Change Card প্রয়োজন!" else "🏷️ Name Change Card Required!",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) "বর্তমান নাম: $currentName" else "Current Name: $currentName",
                        fontWeight = FontWeight.Bold,
                        color = royal.gold
                    )
                    Text(
                        text = if (isBn) {
                            "গেমের নাম পরিবর্তন করতে গেম শপ (Game Shop / Armory) থেকে ৫০ গেম কয়েন দিয়ে একটি Name Change Card কিনতে হবে।"
                        } else {
                            "To change your player name across all games, please purchase a Name Change Card (50 Game Coins) from the Game Shop (Armory)."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDismiss()
                        onGoToGameShop()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = royal.gold,
                        contentColor = Color(0xFF141005)
                    ),
                    modifier = Modifier.testTag("buy_name_change_card_shop_btn")
                ) {
                    Icon(Icons.Default.ShoppingBag, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isBn) "গেম শপে যান (৫০ কয়েন)" else "Go to Game Shop (50 Coins)",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(if (isBn) "পরে কিনব" else "Later")
                }
            }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(
                    text = if (isBn) "🏷️ গেমের নাম পরিবর্তন করুন" else "🏷️ Change Player Name",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF1E293B),
                        border = BorderStroke(1.dp, royal.gold.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = if (isBn) {
                                "🏷️ আপনার কাছে $cardCharges টি Name Change Card আছে"
                            } else {
                                "🏷️ You have $cardCharges Name Change Card(s)"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = royal.gold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = draftName,
                        onValueChange = {
                            draftName = it.take(18)
                            localError = null
                        },
                        singleLine = true,
                        label = {
                            Text(if (isBn) "নতুন গেমার নাম (৩-১৮ অক্ষর)" else "New Gamer Name (3-18 chars)")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("name_change_input_field")
                    )
                    if (localError != null) {
                        Text(
                            text = localError.orEmpty(),
                            color = Color(0xFFEF4444),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = draftName.trim()
                        if (cleaned.length < 3) {
                            localError = if (isBn) "কমপক্ষে ৩ অক্ষরের নাম দিন" else "Enter at least 3 characters"
                        } else {
                            onConfirmChangeName(cleaned)
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF16A34A),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_name_change_btn")
                ) {
                    Text(
                        text = if (isBn) "নাম সেভ করুন (১টি কার্ড)" else "Save Name (Use 1 Card)",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(if (isBn) "বাতিল" else "Cancel")
                }
            }
        )
    }
}

/**
 * Compact Voice Chat + Live Online Emoji Chat + Universal Player Name Change control bar for ALL games.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun UniversalGameCommsStrip(
    gameId: String,
    matchId: String,
    isOnlineMatch: Boolean,
    localUid: String?,
    localDisplayName: String,
    voiceSecondsRemaining: Int,
    equippedVoicePackName: String? = null,
    equippedVoicePackGlyph: String? = null,
    onlineEmojiReactions: List<RoomEmojiReactionDoc>,
    isBn: Boolean,
    onConsumeVoiceSeconds: (Int) -> Unit,
    onSendOnlineEmoji: (String) -> Unit,
    onOpenVoiceShop: () -> Unit,
    nameChangeCardCharges: Int = 0,
    onUseNameChangeCard: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val royal = LocalMidnightRoyalColors.current
    val scope = rememberCoroutineScope()
    val currentConsumeVoice by rememberUpdatedState(onConsumeVoiceSeconds)

    var voiceConnected by remember { mutableStateOf(false) }
    var voiceConnecting by remember { mutableStateOf(false) }
    var micMuted by remember { mutableStateOf(false) }
    var speakerMuted by remember { mutableStateOf(false) }
    var speakingLocal by remember { mutableStateOf(false) }
    var liveRemainingSec by remember(voiceSecondsRemaining) { mutableIntStateOf(voiceSecondsRemaining) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var showBuyVoicePackDialog by remember { mutableStateOf(false) }
    var showNameChangeDialog by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var activeFloatingEmoji by remember { mutableStateOf<FloatingEmojiBanner?>(null) }
    var lastSeenReactionId by remember(matchId) { mutableStateOf<String?>(null) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pendingWebAudioPerm by remember { mutableStateOf<PermissionRequest?>(null) }
    var pendingAutoJoinAfterPerm by remember { mutableStateOf(false) }

    val functionsBaseUrl = "https://us-central1-gen-lang-client-0974217234.cloudfunctions.net"

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun syncVoiceContext(wv: WebView?, remaining: Int = liveRemainingSec) {
        val target = wv ?: return
        val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        val push: (String) -> Unit = { token ->
            val payload = JSONObject().apply {
                put("uid", user?.uid ?: (localUid ?: "local_player"))
                put("displayName", localDisplayName)
                put("matchId", matchId)
                put("gameId", gameId)
                put("idToken", token)
                put("authenticated", user != null && token.isNotBlank())
                put("functionsBaseUrl", functionsBaseUrl)
                put("micGranted", hasMicPermission())
                put("voiceSecondsRemaining", remaining.coerceAtLeast(0))
            }
            val quoted = JSONObject.quote(payload.toString())
            target.post {
                target.evaluateJavascript(
                    "if(window.universalVoice) window.universalVoice.setContext($quoted);",
                    null
                )
            }
        }
        if (user != null) {
            user.getIdToken(false)
                .addOnSuccessListener { res -> push(res.token.orEmpty()) }
                .addOnFailureListener { push("") }
        } else {
            push("")
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingWebAudioPerm
        pendingWebAudioPerm = null
        if (pending != null) {
            runCatching {
                if (granted) pending.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                else pending.deny()
            }
        }
        syncVoiceContext(webViewRef)
        if (granted && pendingAutoJoinAfterPerm) {
            pendingAutoJoinAfterPerm = false
            webViewRef?.evaluateJavascript("if(window.universalVoice) window.universalVoice.join();", null)
        } else {
            pendingAutoJoinAfterPerm = false
            if (!granted) {
                statusNotice = if (isBn) "ভয়েস চ্যাটের জন্য মাইক্রোফোন অনুমতি দিন" else "Microphone permission required for voice chat"
            }
        }
    }

    // Keep JS context updated whenever room or Voice Pack balance changes
    LaunchedEffect(voiceSecondsRemaining, matchId, webViewRef) {
        liveRemainingSec = voiceSecondsRemaining
        syncVoiceContext(webViewRef, voiceSecondsRemaining)
    }

    // Show incoming real-time Firestore Emoji Chat reactions from EITHER player!
    LaunchedEffect(onlineEmojiReactions) {
        val newest = onlineEmojiReactions.firstOrNull() ?: return@LaunchedEffect
        if (newest.id != lastSeenReactionId) {
            val isFirstLoad = lastSeenReactionId == null
            lastSeenReactionId = newest.id
            val ageMs = System.currentTimeMillis() - newest.createdAtMillis
            if (!isFirstLoad || ageMs in 0..8_000L) {
                activeFloatingEmoji = FloatingEmojiBanner(
                    id = newest.id,
                    senderName = if (newest.senderUid == localUid) {
                        if (isBn) "আপনি" else "You"
                    } else {
                        newest.senderName
                    },
                    emoji = newest.emoji,
                    isFromSelf = newest.senderUid == localUid
                )
            }
        }
    }

    // Auto-fade floating emoji reaction after 3.2 seconds
    LaunchedEffect(activeFloatingEmoji?.id) {
        if (activeFloatingEmoji != null) {
            delay(3200L)
            activeFloatingEmoji = null
        }
    }

    // Auto-clear transient status banner
    LaunchedEffect(statusNotice) {
        if (statusNotice != null) {
            delay(3500L)
            statusNotice = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.evaluateJavascript("if(window.universalVoice) window.universalVoice.leave('DISPOSE');", null)
            }
        }
    }

    val jsBridge: UniversalVoiceJsBridge = remember<UniversalVoiceJsBridge> {
        UniversalVoiceJsBridge(
            onEvent = { evt ->
                val type = evt.optString("type")
                voiceConnected = evt.optBoolean("connected", voiceConnected)
                voiceConnecting = evt.optBoolean("connecting", voiceConnecting)
                micMuted = evt.optBoolean("micMuted", micMuted)
                speakerMuted = evt.optBoolean("speakerMuted", speakerMuted)
                speakingLocal = evt.optBoolean("speakingLocal", speakingLocal)
                if (evt.has("remainingSec")) {
                    liveRemainingSec = evt.optInt("remainingSec", liveRemainingSec)
                }
                when (type) {
                    "PACK_EXHAUSTED" -> {
                        voiceConnected = false
                        voiceConnecting = false
                        showBuyVoicePackDialog = true
                    }
                    "AUTH_REQUIRED" -> {
                        statusNotice = if (isBn) {
                            "ভয়েস চ্যাট চালু করতে এরিনা থেকে Google সাইন-ইন করুন"
                        } else {
                            "Sign in with Google in Arena to use live voice chat"
                        }
                    }
                    "ERROR" -> {
                        val msg = evt.optString("message")
                        if (msg.isNotBlank()) statusNotice = msg
                    }
                    "CONNECTED" -> {
                        statusNotice = if (isBn) "🎙️ ভয়েস চ্যাট কানেক্ট হয়েছে!" else "🎙️ Voice Chat Connected!"
                    }
                }
            },
            onConsumedSec = { delta ->
                currentConsumeVoice(delta)
            }
        )
    }

    if (showBuyVoicePackDialog) {
        AlertDialog(
            onDismissRequest = { showBuyVoicePackDialog = false },
            icon = { Icon(Icons.Default.MicOff, contentDescription = null, tint = Color(0xFFEF4444)) },
            title = {
                Text(
                    text = if (isBn) "ভয়েস প্যাক শেষ!" else "Voice Pack Required!",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    text = if (isBn) {
                        "গেমে লাইভ কথা বলার জন্য আপনার ভয়েস টাইম শেষ হয়ে গেছে। গেম খেলে কয়েন জমিয়ে গেম শপ থেকে নতুন ভয়েস প্যাক কিনুন!"
                    } else {
                        "Your voice talk-time limit has been reached! Play games to earn Game Coins and buy a Voice Pack from the Game Shop to talk in-game."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBuyVoicePackDialog = false
                        onOpenVoiceShop()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = royal.gold, contentColor = Color(0xFF141005))
                ) {
                    Icon(Icons.Default.ShoppingBag, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBn) "ভয়েস প্যাক কিনুন" else "Buy Voice Pack", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBuyVoicePackDialog = false }) {
                    Text(if (isBn) "পরে কিনব" else "Later")
                }
            }
        )
    }

    if (showNameChangeDialog) {
        UniversalNameChangeDialog(
            currentName = localDisplayName,
            cardCharges = nameChangeCardCharges,
            isBn = isBn,
            onDismiss = { showNameChangeDialog = false },
            onConfirmChangeName = { newName ->
                onUseNameChangeCard?.invoke(newName)
            },
            onGoToGameShop = onOpenVoiceShop
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Hidden 1x1dp Headless Agora WebView Audio Bridge
        AndroidView(
            modifier = Modifier
                .size(1.dp)
                .alpha(0f),
            factory = { ctx ->
                val loader = WebViewAssetLoader.Builder()
                    .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                    .build()
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(1, 1)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            val req = request ?: return
                            if (!req.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                                req.deny()
                                return
                            }
                            if (hasMicPermission()) {
                                req.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                            } else {
                                pendingWebAudioPerm?.deny()
                                pendingWebAudioPerm = req
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val uri = request?.url ?: return null
                            return loader.shouldInterceptRequest(uri)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            syncVoiceContext(view, liveRemainingSec)
                        }
                    }
                    addJavascriptInterface(jsBridge, "NativeVoiceBridge")
                    loadUrl("https://appassets.androidplatform.net/assets/voice/universal_voice.html")
                    webViewRef = this
                }
            },
            onRelease = { wv ->
                if (webViewRef === wv) webViewRef = null
                runCatching {
                    wv.evaluateJavascript("if(window.universalVoice) window.universalVoice.leave('RELEASE');", null)
                    wv.stopLoading()
                    wv.removeJavascriptInterface("NativeVoiceBridge")
                    wv.loadUrl("about:blank")
                    wv.destroy()
                }
            }
        )

        // Slim Comms Strip: Voice Pack Timer + Connect/Mic/Speaker + Live Emoji Chat Icon
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0D1728).copy(alpha = 0.92f),
            border = BorderStroke(
                width = 1.dp,
                color = if (voiceConnected) Color(0xFF22C55E).copy(alpha = 0.7f) else royal.borderDefault.copy(alpha = 0.75f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("universal_game_comms_bar")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left side: Voice Chat Join/Leave + Remaining Talk Time Badge
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val hasVoicePack = liveRemainingSec > 0
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = when {
                            voiceConnected -> Color(0xFF16A34A).copy(alpha = 0.25f)
                            hasVoicePack -> Color(0xFF2563EB).copy(alpha = 0.22f)
                            else -> Color(0xFFDC2626).copy(alpha = 0.22f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                voiceConnected -> Color(0xFF4ADE80)
                                hasVoicePack -> Color(0xFF60A5FA)
                                else -> Color(0xFFF87171)
                            }
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                if (voiceConnected) {
                                    webViewRef?.evaluateJavascript("if(window.universalVoice) window.universalVoice.leave('USER');", null)
                                } else if (!hasVoicePack) {
                                    showBuyVoicePackDialog = true
                                } else if (!hasMicPermission()) {
                                    pendingAutoJoinAfterPerm = true
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    syncVoiceContext(webViewRef, liveRemainingSec)
                                    webViewRef?.evaluateJavascript("if(window.universalVoice) window.universalVoice.join();", null)
                                }
                            }
                            .testTag("universal_voice_toggle_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            speakingLocal -> Color(0xFF4ADE80)
                                            voiceConnected -> Color(0xFF22C55E)
                                            voiceConnecting -> Color(0xFFFACC15)
                                            hasVoicePack -> Color(0xFF38BDF8)
                                            else -> Color(0xFFEF4444)
                                        }
                                    )
                            )
                            val packGlyph = equippedVoicePackGlyph?.takeIf { it.isNotBlank() } ?: "🎙️"
                            val packLabel = equippedVoicePackName?.takeIf { it.isNotBlank() }
                            val timerLabel = when {
                                voiceConnecting -> if (isBn) "কানেক্ট হচ্ছে..." else "Connecting..."
                                hasVoicePack && packLabel != null -> "$packGlyph $packLabel • ${PlayArmoryCatalog.formatVoiceTime(liveRemainingSec)}"
                                hasVoicePack -> "🎙️ ${PlayArmoryCatalog.formatVoiceTime(liveRemainingSec)}"
                                packLabel != null -> "$packGlyph $packLabel • 00:00"
                                else -> if (isBn) "🎙️ প্যাক কিনুন" else "🎙️ Buy Pack"
                            }
                            Text(
                                text = timerLabel,
                                fontSize = 11.sp,
                                fontFamily = if (hasVoicePack || packLabel != null) FontFamily.Monospace else FontFamily.Default,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("voice_hud_duration_timer")
                            )
                        }
                    }

                    if (voiceConnected) {
                        Surface(
                            shape = CircleShape,
                            color = if (micMuted) Color(0xFF7F1D1D) else Color(0xFF14532D),
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable {
                                    webViewRef?.evaluateJavascript("if(window.universalVoice) window.universalVoice.toggleMic();", null)
                                }
                                .testTag("universal_voice_mic_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (micMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = if (micMuted) "Unmute Mic" else "Mute Mic",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = if (speakerMuted) Color(0xFF7F1D1D) else Color(0xFF1E3A8A),
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable {
                                    webViewRef?.evaluateJavascript("if(window.universalVoice) window.universalVoice.toggleSpeaker();", null)
                                }
                                .testTag("universal_voice_speaker_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (speakerMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = if (speakerMuted) "Unmute Speaker" else "Mute Speaker",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else if (statusNotice != null) {
                        Text(
                            text = statusNotice.orEmpty(),
                            fontSize = 10.sp,
                            color = Color(0xFFFDE68A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Right side: Player Name Change (🏷️) + Live Emoji Chat Button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF1E293B),
                        border = BorderStroke(
                            1.dp,
                            if (nameChangeCardCharges > 0) Color(0xFF38BDF8) else royal.gold.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { showNameChangeDialog = true }
                            .testTag("universal_name_change_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(text = "🏷️", fontSize = 11.sp)
                            Text(
                                text = localDisplayName.take(10),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "✏️",
                                fontSize = 9.sp
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (showEmojiPicker) Color(0xFFF59E0B) else Color(0xFF1E293B),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.7f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { showEmojiPicker = !showEmojiPicker }
                            .testTag("universal_emoji_chat_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.EmojiEmotions,
                                contentDescription = if (isBn) "ইমোজি চ্যাট" else "Emoji Chat",
                                tint = if (showEmojiPicker) Color(0xFF141005) else Color(0xFFFBBF24),
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isBn) "ইমোজি" else "Emoji",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (showEmojiPicker) Color(0xFF141005) else Color.White
                            )
                        }
                    }
                }
            }
        }

        // Expandable Quick-Pick Emoji Bar
        AnimatedVisibility(
            visible = showEmojiPicker,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 }
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF111C30),
                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .testTag("universal_emoji_picker_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UNIVERSAL_GAME_EMOJIS.forEach { emoji ->
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF1E293B),
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable {
                                    showEmojiPicker = false
                                    if (isOnlineMatch) {
                                        onSendOnlineEmoji(emoji)
                                        activeFloatingEmoji = FloatingEmojiBanner(
                                            id = "local_${System.currentTimeMillis()}",
                                            senderName = if (isBn) "আপনি" else "You",
                                            emoji = emoji,
                                            isFromSelf = true
                                        )
                                    } else {
                                        activeFloatingEmoji = FloatingEmojiBanner(
                                            id = "local_${System.currentTimeMillis()}",
                                            senderName = if (isBn) "আপনি" else "You",
                                            emoji = emoji,
                                            isFromSelf = true
                                        )
                                        // Playful opponent bot reaction in offline mode
                                        scope.launch {
                                            delay(1150L)
                                            val reply = listOf("🔥", "😎", "👏", "😂", "💪").random()
                                            activeFloatingEmoji = FloatingEmojiBanner(
                                                id = "bot_${System.currentTimeMillis()}",
                                                senderName = if (isBn) "প্রতিপক্ষ" else "Opponent",
                                                emoji = reply,
                                                isFromSelf = false
                                            )
                                        }
                                    }
                                }
                                .testTag("emoji_pick_$emoji")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(text = emoji, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }

        // Animated Live Floating Emoji Reaction Bubble (visible to both players!)
        AnimatedVisibility(
            visible = activeFloatingEmoji != null,
            enter = fadeIn() + scaleIn(initialScale = 0.72f),
            exit = fadeOut() + scaleOut(targetScale = 0.8f),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            activeFloatingEmoji?.let { banner ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (banner.isFromSelf) Color(0xFF1E3A8A) else Color(0xFF7C2D12),
                    border = BorderStroke(
                        1.5.dp,
                        if (banner.isFromSelf) Color(0xFF60A5FA) else Color(0xFFF59E0B)
                    ),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .testTag("live_emoji_reaction_bubble")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = banner.emoji, fontSize = 22.sp)
                        Text(
                            text = banner.senderName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
