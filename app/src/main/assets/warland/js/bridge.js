// War Land 3D - Android Kotlin Javascript Bridge & Communication Layer

class WarLandBridge {
    constructor() {
        this.playerName = "Warrior_Pro";
        this.userProfilePic = null;
        this.equippedSkin = "war_char_commando";
        this.equippedGunSkin = "war_gun_dragon_ak";
        this.pendingVoiceCtx = null;
        this.setupBridge();
    }

    setupBridge() {
        // Exposed methods called from Android Kotlin WebView
        window.setPlayerData = (name, profilePic, charSkin, gunSkin) => {
            if (name) {
                this.playerName = name;
                window.playerIgn = name;
                const nameEl = document.getElementById('playerIgnDisplay');
                if (nameEl) nameEl.textContent = name;
                if (window.warLandVoice && typeof window.warLandVoice.setSessionContext === 'function') {
                    window.warLandVoice.setSessionContext({ displayName: name });
                }
            }
            if (profilePic) {
                this.userProfilePic = profilePic;
                const picEl = document.getElementById('playerProfileImg');
                if (picEl) {
                    picEl.src = profilePic;
                    picEl.style.display = 'block';
                }
            }
            if (charSkin) {
                this.equippedSkin = charSkin;
                if (window.player && typeof window.player.applySkin === 'function') {
                    window.player.applySkin(charSkin);
                }
            }
            if (gunSkin) {
                this.equippedGunSkin = gunSkin;
                if (window.player && typeof window.player.applyWeaponSkin === 'function') {
                    window.player.applyWeaponSkin(gunSkin);
                }
            }
        };

        // Voice Chat Firebase Auth & Match Context Bridge (ZERO secrets — ID token only!)
        window.setVoiceSessionContext = (ctxOrJson) => {
            try {
                const ctx = typeof ctxOrJson === 'string' ? JSON.parse(ctxOrJson) : ctxOrJson;
                this.pendingVoiceCtx = ctx;
                if (window.warLandVoice && typeof window.warLandVoice.setSessionContext === 'function') {
                    window.warLandVoice.setSessionContext(ctx);
                }
            } catch (err) {
                console.warn('[Bridge] Invalid voice session context:', err && err.message);
            }
        };

        window.setVoicePackSeconds = (seconds) => {
            if (window.warLandVoice && typeof window.warLandVoice.setVoicePackSeconds === 'function') {
                window.warLandVoice.setVoicePackSeconds(seconds);
            }
        };

        window.setVoicePackState = (seconds, label, glyph) => {
            if (window.warLandVoice && typeof window.warLandVoice.setVoicePackState === 'function') {
                window.warLandVoice.setVoicePackState(seconds, label, glyph);
            } else if (window.warLandVoice && typeof window.warLandVoice.setVoicePackSeconds === 'function') {
                window.warLandVoice.setVoicePackSeconds(seconds);
            }
        };

        window.onAndroidMicPermissionResult = (granted) => {
            if (window.warLandVoice && typeof window.warLandVoice.onMicPermissionResult === 'function') {
                window.warLandVoice.onMicPermissionResult(Boolean(granted));
            }
        };

        window.onAndroidAuthTokenRefreshed = (idToken) => {
            if (window.warLandVoice && typeof window.warLandVoice.onAuthTokenRefreshed === 'function') {
                window.warLandVoice.onAuthTokenRefreshed(idToken);
            }
        };

        // Real-Time Online Emote / Emoji Synchronization Bridge (from Firestore Room -> 3D Characters)
        this.pendingRemoteEmotes = [];
        window.onRemotePlayerEmote = (payloadOrJson) => {
            try {
                const payload = typeof payloadOrJson === 'string'
                    ? JSON.parse(payloadOrJson)
                    : (payloadOrJson || {});
                if (window.multiplayer && typeof window.multiplayer.receiveRemoteEmote === 'function') {
                    window.multiplayer.receiveRemoteEmote(payload);
                } else if (window.gameEngine && typeof window.gameEngine.handleRemotePlayerEmote === 'function') {
                    window.gameEngine.handleRemotePlayerEmote(payload);
                } else {
                    this.pendingRemoteEmotes.push(payload);
                    if (this.pendingRemoteEmotes.length > 10) this.pendingRemoteEmotes.shift();
                }
            } catch (err) {
                console.warn('[Bridge] Invalid remote emote payload:', err && err.message);
            }
        };

        // Direct synchronized emote trigger helper (maps emoji/emote ID -> local/remote character animation)
        window.triggerSyncedEmote = (emoteOrEmoji, senderName = null, targetLocal = false) => {
            window.onRemotePlayerEmote({
                id: 'sync_' + Date.now() + '_' + Math.random().toString(36).slice(2, 6),
                senderUid: targetLocal ? 'local_sync' : ('peer_' + (senderName || 'online')),
                senderName: senderName || 'Online Player',
                emoteId: emoteOrEmoji,
                glyph: emoteOrEmoji,
                targetLocal: Boolean(targetLocal),
                timestamp: Date.now()
            });
        };

        window.requestPlayerNameChange = () => {
            if (window.AndroidBridge && typeof window.AndroidBridge.requestNameChange === 'function') {
                window.AndroidBridge.requestNameChange();
            }
        };

        window.exitGameToArena = () => {
            if (window.warLandVoice && typeof window.warLandVoice.leaveMatch === 'function') {
                try { window.warLandVoice.leaveMatch('EXIT'); } catch (_) {}
            }
            if (window.AndroidBridge && typeof window.AndroidBridge.exitToArena === 'function') {
                window.AndroidBridge.exitToArena();
            } else {
                console.log("[Bridge] Exit clicked (Browser Preview Mode)");
                window.history.back();
            }
        };

        window.onMatchCompleted = (kills, rank, coins) => {
            if (window.warLandVoice && typeof window.warLandVoice.leaveMatch === 'function') {
                try { window.warLandVoice.leaveMatch('MATCH_OVER'); } catch (_) {}
            }
            if (window.AndroidBridge && typeof window.AndroidBridge.onMatchResult === 'function') {
                window.AndroidBridge.onMatchResult(kills, rank, coins);
            } else {
                console.log(`[Bridge] Match finished: Kills=${kills}, Rank=${rank}, Won=${coins} coins`);
            }
        };

        window.addEventListener('error', (ev) => {
            if (!window.gameEngine || !window.gameEngine.renderer) {
                const msg = (ev && ev.message) ? ev.message : 'War Land script initialization error';
                console.error('[Bridge] Fatal boot error:', msg);
            }
        });
    }
}

window.warLandBridge = new WarLandBridge();
