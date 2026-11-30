// =========================================================================
// WARLAND 3D — DECOUPLED AGORA REAL-TIME VOICE CHAT CONTROLLER (v2.0)
// =========================================================================
// - Completely independent from Three.js physics & movement loop
// - Zero hardcoded App Certificates or RTC tokens in frontend code
// - Calls Firebase Cloud Functions (`requestVoiceToken` & `reportVoiceUsage`)
//   authenticated via Firebase Auth ID token
// - Strict Match Session Consistency: keeps the match-locked Agora App ID
//   across reconnects, channel switches (SQUAD <-> ALL), and token renewals
// - Low-latency parallel connect pipeline (SDK pre-warm + parallel token/mic)
// - AbortController timeouts, exponential-backoff auto-reconnect, online
//   recovery, background timer clamping, and zero-thrash DOM roster diffing
// - Live Voice Activity Indicator, 3D Floating Speaking Sprites above local
//   & remote squad/peer heads, Push-To-Talk, and full audio track cleanup.
// =========================================================================

class WarLandVoiceChatController {
    constructor() {
        this.sdkUrl = 'https://download.agora.io/sdk/release/AgoraRTC_N-4.22.0.js';
        this.sdkLoadPromise = null;

        this.sessionCtx = {
            uid: 'local_player',
            displayName: window.playerIgn || 'Warrior_Pro',
            matchId: null,
            squadId: 'sq_alpha',
            mode: 'BATTLE_ROYALE',
            idToken: '',
            authenticated: false,
            functionsBaseUrl: 'https://us-central1-gen-lang-client-0974217234.cloudfunctions.net',
            micGranted: false,
            voiceSecondsRemaining: 0,
            voicePackLabel: '',
            voicePackGlyph: ''
        };
        this.voiceSecondsRemaining = 0;
        this.voicePackLabel = '';
        this.voicePackGlyph = '';
        this.pendingConsumedSec = 0;
        this.voicePackTickTimer = null;
        this._lastVoiceTickMs = 0;

        this.engineRef = null;
        this.rtcClient = null;
        this.localAudioTrack = null;
        this.remoteAudioTracks = new Map(); // uid -> Agora RemoteAudioTrack

        // Voice state & concurrency guards
        this.state = 'IDLE'; // IDLE | CONNECTING | CONNECTED | PAUSED_QUOTA | OFFLINE | ERROR
        this.channelScope = 'SQUAD'; // 'SQUAD' (4-player squad) | 'MATCH' (all match)
        this.lockedProviderId = null;
        this.lockedProviderName = '';
        this.lockedAppId = null;
        this.currentChannelName = null;

        this.micMuted = false;
        this.speakerMuted = false;
        this.pttEnabled = false;
        this.pttHolding = false;

        // Connected participant-minute accounting (tracks real connected seconds only)
        this.connectedSinceMs = null;
        this.reportedSeconds = 0;
        this.usageHeartbeatTimer = null;

        // Network quality & reconnect telemetry
        this._reconnectAttempts = 0;
        this._maxReconnectAttempts = 3;
        this._reconnectTimer = null;
        this._isConnecting = false;
        this._isSwitchingChannel = false;
        this._lastConnectLatencyMs = 0;
        this._networkQuality = { uplink: 0, downlink: 0 };

        // Participants map (SQUAD shows up to 4; MATCH allows up to 16)
        // uid -> { uid, name, isLocal, micOn, speaking, volumeLevel }
        this.participants = new Map();
        this._rosterNodes = new Map(); // uid -> { row, micIcon, nameSpan }

        // 3D Floating Speaking Indicator sprites above character heads
        this.localSpeakingSprite = null;
        this.localSpeakingTex = null;
        this.remoteSpeakingSprites = new Map(); // uid -> THREE.Sprite
        this.spritePulsePhase = 0;

        this._tokenRefreshResolver = null;
        this._micPermResolver = null;
        this._hasAutoJoined = false;
        this._hasLeftMatch = false;

        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', () => this.bindUi());
        } else {
            this.bindUi();
        }

        // Pre-warm Agora SDK in background while online to shave ~500-1500ms off cold join
        if (typeof navigator === 'undefined' || navigator.onLine !== false) {
            setTimeout(() => {
                if (!this._hasLeftMatch && !window.AgoraRTC && !this.sdkLoadPromise) {
                    this.loadAgoraSdk().catch(() => {});
                }
            }, 350);
        }

        // Recover gracefully when mobile network transitions offline -> online
        window.addEventListener('online', () => {
            if (this._hasLeftMatch) return;
            if (this.state === 'OFFLINE' || this.state === 'ERROR') {
                this._reconnectAttempts = 0;
                if (this.voiceSecondsRemaining > 0 && this.sessionCtx.authenticated && this.sessionCtx.idToken) {
                    this.showStatusBanner('Network restored — reconnecting squad voice...', 'info');
                    this.connectToVoiceChannel(true);
                }
            }
        });

        window.addEventListener('offline', () => {
            if (this.state === 'CONNECTED' || this.state === 'CONNECTING') {
                this.showStatusBanner('Network offline — waiting to reconnect voice...', 'warn');
            }
        });

        // Prevent timer drift when Android WebView is backgrounded and resumed
        document.addEventListener('visibilitychange', () => {
            if (!document.hidden) {
                this._lastVoiceTickMs = Date.now();
            }
        });

        // Guaranteed audio resource & usage cleanup on tab close / navigation
        window.addEventListener('pagehide', () => this.leaveMatch('PAGEHIDE', true));
        window.addEventListener('beforeunload', () => this.leaveMatch('UNLOAD', true));
    }

    setSessionContext(raw) {
        try {
            const parsed = typeof raw === 'string' ? JSON.parse(raw) : (raw || {});
            const prevMatchId = this.sessionCtx.matchId;
            this.sessionCtx = Object.assign({}, this.sessionCtx, parsed);
            if (typeof parsed.voiceSecondsRemaining === 'number') {
                this.voiceSecondsRemaining = Math.max(0, Math.floor(parsed.voiceSecondsRemaining));
            }
            if (typeof parsed.voicePackLabel === 'string') {
                this.voicePackLabel = parsed.voicePackLabel.trim();
            }
            if (typeof parsed.voicePackGlyph === 'string') {
                this.voicePackGlyph = parsed.voicePackGlyph.trim();
            }
            this._ensureLocalParticipantEntry();
            this.renderRoster();
            this.renderControls();

            // If room/match ID changed after initial placeholder, reset auto-join gate cleanly
            if (parsed.matchId && prevMatchId && parsed.matchId !== prevMatchId && this.state !== 'CONNECTED') {
                this._hasAutoJoined = false;
            }

            // If match is already live and we haven't actually connected yet, auto-join now
            if (
                this.engineRef &&
                !this._hasAutoJoined &&
                !this._hasLeftMatch &&
                !this._isConnecting &&
                this.state !== 'CONNECTED' &&
                this.voiceSecondsRemaining > 0 &&
                this.sessionCtx.authenticated &&
                this.sessionCtx.idToken
            ) {
                this.autoJoinMatchVoice();
            }
        } catch (err) {
            console.warn('[WarLandVoice] Failed to parse voice session context:', err);
        }
    }

    setVoicePackSeconds(seconds) {
        const nextSec = Math.max(0, Math.floor(Number(seconds) || 0));
        this.voiceSecondsRemaining = nextSec;
        this.sessionCtx.voiceSecondsRemaining = nextSec;
        if (this.state === 'CONNECTED' && nextSec <= 0) {
            this._handleVoicePackExhausted();
        }
        this.renderControls();
    }

    setVoicePackState(seconds, label, glyph) {
        if (typeof label === 'string') {
            this.voicePackLabel = label.trim();
            this.sessionCtx.voicePackLabel = this.voicePackLabel;
        }
        if (typeof glyph === 'string') {
            this.voicePackGlyph = glyph.trim();
            this.sessionCtx.voicePackGlyph = this.voicePackGlyph;
        }
        this.setVoicePackSeconds(seconds);
    }

    _formatVoiceClock(totalSec) {
        const s = Math.max(0, Math.floor(totalSec || 0));
        const h = Math.floor(s / 3600);
        const m = Math.floor((s % 3600) / 60);
        const rem = s % 60;
        const pad = (n) => (n < 10 ? '0' + n : String(n));
        return h > 0 ? `${h}:${pad(m)}:${pad(rem)}` : `${pad(m)}:${pad(rem)}`;
    }

    _flushVoicePackDelta(force = false) {
        const whole = Math.floor(this.pendingConsumedSec);
        if (whole <= 0 && !force) return;
        if (whole > 0) {
            this.pendingConsumedSec -= whole;
            if (window.AndroidBridge && typeof window.AndroidBridge.onVoiceSecondsConsumed === 'function') {
                try { window.AndroidBridge.onVoiceSecondsConsumed(whole); } catch (_) {}
            }
        }
    }

    _startVoicePackTimer() {
        this._stopVoicePackTimer();
        this._lastVoiceTickMs = Date.now();
        this.voicePackTickTimer = setInterval(() => {
            if (this.state !== 'CONNECTED') return;
            const now = Date.now();
            // Do not drain voice pack time while Android WebView is backgrounded/paused
            if (document.hidden) {
                this._lastVoiceTickMs = now;
                return;
            }
            // Clamp dtSec <= 5s to protect against WebView timer suspend spikes
            const rawDt = Math.max(0, (now - this._lastVoiceTickMs) / 1000);
            const dtSec = Math.min(5, rawDt);
            this._lastVoiceTickMs = now;
            if (dtSec <= 0) return;

            this.voiceSecondsRemaining = Math.max(0, this.voiceSecondsRemaining - dtSec);
            this.pendingConsumedSec += dtSec;
            if (this.pendingConsumedSec >= 5) {
                this._flushVoicePackDelta(false);
            }
            this.renderControls();
            if (this.voiceSecondsRemaining <= 0.1) {
                this._handleVoicePackExhausted();
            }
        }, 1000);
    }

    _stopVoicePackTimer() {
        if (this.voicePackTickTimer) {
            clearInterval(this.voicePackTickTimer);
            this.voicePackTickTimer = null;
        }
    }

    _clearReconnectTimer() {
        if (this._reconnectTimer) {
            clearTimeout(this._reconnectTimer);
            this._reconnectTimer = null;
        }
    }

    _scheduleReconnect(reason = 'NETWORK') {
        if (this._hasLeftMatch || this.voiceSecondsRemaining <= 0) return;
        if (!this.sessionCtx.authenticated || !this.sessionCtx.idToken) return;
        if (this._reconnectAttempts >= this._maxReconnectAttempts) return;
        if (typeof navigator !== 'undefined' && navigator.onLine === false) return;

        this._clearReconnectTimer();
        const attempt = this._reconnectAttempts + 1;
        this._reconnectAttempts = attempt;
        const delayMs = 1500 * Math.pow(2, attempt - 1); // 1.5s -> 3s -> 6s

        this.showStatusBanner(`Voice reconnecting (${attempt}/${this._maxReconnectAttempts})...`, 'warn');
        this._reconnectTimer = setTimeout(() => {
            this._reconnectTimer = null;
            if (!this._hasLeftMatch && this.state !== 'CONNECTED' && !this._isConnecting) {
                this.connectToVoiceChannel(true);
            }
        }, delayMs);
    }

    _handleVoicePackExhausted() {
        this._clearReconnectTimer();
        this._stopVoicePackTimer();
        this._flushVoicePackDelta(true);
        this.micMuted = true;
        this.state = 'PAUSED_QUOTA';
        try {
            if (this.localAudioTrack) {
                this.localAudioTrack.setMuted(true);
            }
            if (this.rtcClient && this.rtcClient.connectionState !== 'DISCONNECTED') {
                this.rtcClient.leave().catch(() => {});
            }
        } catch (_) {}
        this.renderControls();
        this.renderRoster();
        this.showStatusBanner(
            '🎙️ ভয়েস প্যাক শেষ! গেম খেলে কয়েন জমিয়ে গেম শপ থেকে ভয়েস প্যাক কিনুন। (Earn coins & buy Voice Pack in Game Shop)',
            'warn'
        );
    }

    onMicPermissionResult(granted) {
        this.sessionCtx.micGranted = Boolean(granted);
        if (this._micPermResolver) {
            const resolve = this._micPermResolver;
            this._micPermResolver = null;
            resolve(Boolean(granted));
        }
        if (!granted) {
            this.showStatusBanner('Microphone permission denied — you can still listen to squad audio.', 'warn');
            this.micMuted = true;
            this.renderControls();
            this.renderRoster();
        }
    }

    onAuthTokenRefreshed(newToken) {
        if (typeof newToken === 'string' && newToken.length > 0) {
            this.sessionCtx.idToken = newToken;
            this.sessionCtx.authenticated = true;
        }
        if (this._tokenRefreshResolver) {
            const resolve = this._tokenRefreshResolver;
            this._tokenRefreshResolver = null;
            resolve(this.sessionCtx.idToken || '');
        }
    }

    onMatchReady(engine) {
        this.engineRef = engine;
        this._hasLeftMatch = false;
        this._ensureLocalParticipantEntry();
        this._attachLocal3DSpeakingSprite();
        this.renderControls();
        this.renderRoster();

        if (!this._hasAutoJoined && !this._isConnecting) {
            this.autoJoinMatchVoice();
        }
    }

    _ensureLocalParticipantEntry() {
        const uid = this.sessionCtx.uid || 'local_player';
        const displayName = this.sessionCtx.displayName || window.playerIgn || 'You';
        const prev = this.participants.get(uid);
        this.participants.set(uid, {
            uid,
            name: displayName,
            isLocal: true,
            micOn: !this.micMuted && (!this.pttEnabled || this.pttHolding),
            speaking: prev ? prev.speaking : false,
            volumeLevel: prev ? prev.volumeLevel : 0
        });
    }

    bindUi() {
        const btnMic = document.getElementById('btnVoiceMic');
        const btnSpeaker = document.getElementById('btnVoiceSpeaker');
        const btnChannel = document.getElementById('btnVoiceChannel');
        const btnPttMode = document.getElementById('btnVoicePttMode');
        const btnPttHold = document.getElementById('btnVoicePtt');

        if (btnMic) {
            btnMic.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggleMicMute();
            });
        }
        if (btnSpeaker) {
            btnSpeaker.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggleSpeakerMute();
            });
        }
        if (btnChannel) {
            btnChannel.addEventListener('click', (e) => {
                e.stopPropagation();
                this.toggleChannelScope();
            });
        }
        if (btnPttMode) {
            btnPttMode.addEventListener('click', (e) => {
                e.stopPropagation();
                this.togglePttMode();
            });
        }

        if (btnPttHold) {
            const startHold = (e) => {
                e.preventDefault();
                e.stopPropagation();
                this.setPttHolding(true);
            };
            const endHold = (e) => {
                e.preventDefault();
                e.stopPropagation();
                this.setPttHolding(false);
            };
            btnPttHold.addEventListener('touchstart', startHold, { passive: false });
            btnPttHold.addEventListener('touchend', endHold, { passive: false });
            btnPttHold.addEventListener('touchcancel', endHold, { passive: false });
            btnPttHold.addEventListener('mousedown', startHold);
            window.addEventListener('mouseup', () => {
                if (this.pttHolding) this.setPttHolding(false);
            });
        }

        // Desktop hotkey: Hold 'V' for Push-to-Talk
        window.addEventListener('keydown', (e) => {
            if (e.code === 'KeyV' && this.pttEnabled && !this.pttHolding) {
                this.setPttHolding(true);
            }
        });
        window.addEventListener('keyup', (e) => {
            if (e.code === 'KeyV' && this.pttEnabled && this.pttHolding) {
                this.setPttHolding(false);
            }
        });

        this.renderControls();
        this.renderRoster();
    }

    async autoJoinMatchVoice() {
        if (this._hasAutoJoined || this._hasLeftMatch || this._isConnecting) return;

        // Preconditions checked BEFORE setting `_hasAutoJoined = true` so deferred
        // `setSessionContext` from Kotlin FirebaseAuth is never permanently blocked!
        if (this.voiceSecondsRemaining <= 0) {
            this.state = 'PAUSED_QUOTA';
            this.micMuted = true;
            this.renderControls();
            this.showStatusBanner(
                '🎙️ গেমে কথা বলতে গেম শপ থেকে ভয়েস প্যাক কিনুন! (Buy a Voice Pack in Game Shop)',
                'warn'
            );
            return;
        }

        if (typeof navigator !== 'undefined' && navigator.onLine === false) {
            this.state = 'OFFLINE';
            this.renderControls();
            this.showStatusBanner('Offline mode — Squad voice will connect automatically when online.', 'info');
            return;
        }

        if (!this.sessionCtx.authenticated || !this.sessionCtx.idToken) {
            this.state = 'OFFLINE';
            this.renderControls();
            this.showStatusBanner('Sign in with Google in FinPlay Arena to enable live Agora squad voice.', 'info');
            return;
        }

        if (!this.sessionCtx.matchId) {
            this.sessionCtx.matchId = 'wl_' + Math.random().toString(36).slice(2, 12);
        }

        this._hasAutoJoined = true;
        await this.connectToVoiceChannel(false);
    }

    async loadAgoraSdk() {
        if (window.AgoraRTC) return window.AgoraRTC;
        if (this.sdkLoadPromise) return this.sdkLoadPromise;

        this.sdkLoadPromise = new Promise((resolve, reject) => {
            let settled = false;
            const script = document.createElement('script');
            script.src = this.sdkUrl;
            script.async = true;

            const cleanupFail = (msg) => {
                if (settled) return;
                settled = true;
                clearTimeout(timeoutId);
                // Reset cached promise so subsequent retries can reload after transient network blips
                this.sdkLoadPromise = null;
                try { script.remove(); } catch (_) {}
                reject(new Error(msg));
            };

            const timeoutId = setTimeout(() => {
                cleanupFail('Agora RTC SDK load timed out');
            }, 9000);

            script.onload = () => {
                if (settled) return;
                settled = true;
                clearTimeout(timeoutId);
                if (window.AgoraRTC) {
                    try {
                        window.AgoraRTC.setLogLevel(3); // Errors only — never log sensitive payloads
                    } catch (_) {}
                    resolve(window.AgoraRTC);
                } else {
                    this.sdkLoadPromise = null;
                    reject(new Error('AgoraRTC global missing after SDK load'));
                }
            };
            script.onerror = () => cleanupFail('Agora RTC SDK unreachable');
            document.head.appendChild(script);
        });
        return this.sdkLoadPromise;
    }

    async requestFreshFirebaseToken() {
        if (window.AndroidBridge && typeof window.AndroidBridge.refreshVoiceAuthToken === 'function') {
            return new Promise((resolve) => {
                this._tokenRefreshResolver = resolve;
                window.AndroidBridge.refreshVoiceAuthToken();
                setTimeout(() => {
                    if (this._tokenRefreshResolver) {
                        this._tokenRefreshResolver = null;
                        resolve(this.sessionCtx.idToken || '');
                    }
                }, 4000);
            });
        }
        return this.sessionCtx.idToken || '';
    }

    async requestMicrophonePermission() {
        if (this.sessionCtx.micGranted) return true;
        if (window.AndroidBridge && typeof window.AndroidBridge.requestMicPermission === 'function') {
            return new Promise((resolve) => {
                this._micPermResolver = resolve;
                window.AndroidBridge.requestMicPermission();
                setTimeout(() => {
                    if (this._micPermResolver) {
                        this._micPermResolver = null;
                        resolve(this.sessionCtx.micGranted);
                    }
                }, 8000);
            });
        }
        return true;
    }

    async fetchVoiceToken(isReconnect = false) {
        const idToken = isReconnect
            ? await this.requestFreshFirebaseToken()
            : (this.sessionCtx.idToken || '');
        if (!idToken) {
            return { available: false, reason: 'UNAUTHENTICATED', message: 'Sign in required for squad voice.' };
        }

        const endpoint = `${this.sessionCtx.functionsBaseUrl}/requestVoiceToken`;
        const controller = (typeof AbortController !== 'undefined') ? new AbortController() : null;
        const timeoutId = controller ? setTimeout(() => controller.abort(), 8000) : null;

        try {
            const resp = await fetch(endpoint, {
                method: 'POST',
                signal: controller ? controller.signal : undefined,
                headers: {
                    'Content-Type': 'application/json',
                    'Authorization': `Bearer ${idToken}`
                },
                body: JSON.stringify({
                    matchId: this.sessionCtx.matchId,
                    squadId: this.sessionCtx.squadId || 'sq_alpha',
                    channelScope: this.channelScope,
                    isReconnect: Boolean(isReconnect)
                })
            });

            if (!resp.ok) {
                throw new Error(`Voice token service responded with HTTP ${resp.status}`);
            }
            return await resp.json();
        } catch (err) {
            if (err && err.name === 'AbortError') {
                throw new Error('Voice token request timed out');
            }
            throw err;
        } finally {
            if (timeoutId) clearTimeout(timeoutId);
        }
    }

    async _ensureLocalAudioTrackPublished(AgoraRTC) {
        if (!this.rtcClient || this.rtcClient.connectionState !== 'CONNECTED') return false;
        const sdk = AgoraRTC || window.AgoraRTC;
        if (!sdk) return false;

        if (!this.localAudioTrack) {
            this.localAudioTrack = await sdk.createMicrophoneAudioTrack({
                encoderConfig: 'speech_low_quality',
                AEC: true,
                ANS: true,
                AGC: true
            });
        }
        const shouldPublishLive = !this.micMuted && (!this.pttEnabled || this.pttHolding);
        await this.localAudioTrack.setMuted(!shouldPublishLive);

        const alreadyPublished = Array.isArray(this.rtcClient.localTracks) &&
            this.rtcClient.localTracks.includes(this.localAudioTrack);
        if (!alreadyPublished) {
            await this.rtcClient.publish([this.localAudioTrack]);
        }
        return true;
    }

    async connectToVoiceChannel(isReconnect = false) {
        if (this._hasLeftMatch || this._isConnecting) return;
        this._isConnecting = true;
        this._clearReconnectTimer();
        this.state = 'CONNECTING';
        this.renderControls();

        const tStart = performance.now();
        try {
            // Parallelize SDK load, token fetch, and mic permission check (cuts cold join latency ~50-65%)
            const [AgoraRTC, tokenData, micOk] = await Promise.all([
                this.loadAgoraSdk(),
                this.fetchVoiceToken(isReconnect),
                this.requestMicrophonePermission().catch(() => false)
            ]);

            if (this._hasLeftMatch) return;

            if (!tokenData || !tokenData.available) {
                const reason = tokenData?.reason || 'UNAVAILABLE';
                this.state = reason === 'VOICE_QUOTA_EXHAUSTED' ? 'PAUSED_QUOTA' : 'OFFLINE';
                this.renderControls();
                this.showStatusBanner(
                    tokenData?.message || 'Voice chat is currently unavailable. Gameplay continues normally.',
                    reason === 'VOICE_QUOTA_EXHAUSTED' ? 'warn' : 'info'
                );
                return;
            }

            // Strict Match Session Consistency check on client side as well
            if (this.lockedAppId && this.lockedAppId !== tokenData.appId) {
                console.warn('[WarLandVoice] Prevented mid-match App ID change.');
                this.state = 'OFFLINE';
                this.renderControls();
                return;
            }
            this.lockedProviderId = tokenData.providerId;
            this.lockedProviderName = tokenData.providerName || 'Agora Voice';
            this.lockedAppId = tokenData.appId;
            this.currentChannelName = tokenData.channelName;

            if (!this.rtcClient) {
                this.rtcClient = AgoraRTC.createClient({ mode: 'rtc', codec: 'vp8' });
                this._bindAgoraClientEvents(this.rtcClient);
            } else if (this.rtcClient.connectionState && this.rtcClient.connectionState !== 'DISCONNECTED') {
                // Guard against Agora INVALID_OPERATION on reconnect / token-did-expire
                try {
                    await this.rtcClient.leave();
                } catch (_) {}
                this.remoteAudioTracks.clear();
            }

            await this.rtcClient.join(
                tokenData.appId,
                tokenData.channelName,
                tokenData.token,
                tokenData.uid
            );

            // Enable real-time audio volume indicator for speaking badges & 3D indicators
            try {
                this.rtcClient.enableAudioVolumeIndicator();
            } catch (_) {}

            if (micOk) {
                try {
                    await this._ensureLocalAudioTrackPublished(AgoraRTC);
                } catch (micErr) {
                    console.warn('[WarLandVoice] Microphone capture unavailable (listen-only mode):', micErr.message);
                    this.micMuted = true;
                    this.showStatusBanner('Microphone unavailable — connected in listen-only mode.', 'warn');
                }
            } else {
                this.micMuted = true;
            }

            this._lastConnectLatencyMs = Math.round(performance.now() - tStart);
            this._reconnectAttempts = 0;
            this.state = 'CONNECTED';
            this.connectedSinceMs = Date.now();
            this.reportedSeconds = 0;
            this._startUsageHeartbeat();
            this._startVoicePackTimer();
            this._ensureLocalParticipantEntry();
            this.renderControls();
            this.renderRoster();
            this.showStatusBanner(
                `🎙️ ${this.channelScope === 'SQUAD' ? 'Squad' : 'Match'} Voice Connected (${this._formatVoiceClock(this.voiceSecondsRemaining)})`,
                'ok'
            );
        } catch (err) {
            console.warn('[WarLandVoice] Voice connection skipped/failed:', err && err.message);
            this.state = 'OFFLINE';
            this.renderControls();
            this.showStatusBanner('Voice server offline — retrying automatically.', 'info');
            this._scheduleReconnect('CONNECT_FAILED');
        } finally {
            this._isConnecting = false;
        }
    }

    _bindAgoraClientEvents(client) {
        client.on('user-joined', (user) => {
            const uid = String(user.uid);
            const maxVisible = this.channelScope === 'MATCH' ? 16 : 4;
            if (!this.participants.has(uid) && this.participants.size < maxVisible) {
                this.participants.set(uid, {
                    uid,
                    name: `Squad_${uid.slice(-4).toUpperCase()}`,
                    isLocal: false,
                    micOn: true,
                    speaking: false,
                    volumeLevel: 0
                });
                this.renderRoster();
            }
        });

        client.on('user-published', async (user, mediaType) => {
            if (mediaType !== 'audio') return;
            try {
                await client.subscribe(user, mediaType);
                const audioTrack = user.audioTrack;
                if (audioTrack) {
                    const uid = String(user.uid);
                    this.remoteAudioTracks.set(uid, audioTrack);
                    audioTrack.setVolume(this.speakerMuted ? 0 : 100);
                    audioTrack.play();
                    const p = this.participants.get(uid);
                    if (p) {
                        p.micOn = true;
                        this.renderRoster();
                    }
                }
            } catch (err) {
                console.warn('[WarLandVoice] Failed to subscribe to remote audio:', err.message);
            }
        });

        client.on('user-unpublished', (user, mediaType) => {
            if (mediaType !== 'audio') return;
            const uid = String(user.uid);
            this.remoteAudioTracks.delete(uid);
            const p = this.participants.get(uid);
            if (p) {
                p.micOn = false;
                p.speaking = false;
                this.renderRoster();
            }
        });

        client.on('user-left', (user) => {
            const uid = String(user.uid);
            this.remoteAudioTracks.delete(uid);
            this.participants.delete(uid);
            this._disposeRemoteSpeakingSprite(uid);
            this.renderRoster();
        });

        // Live Voice Activity Indicator for all speakers (local + remote squadmates)
        client.on('volume-indicator', (volumes) => {
            let changed = false;
            for (const v of volumes) {
                const uid = String(v.uid);
                const p = this.participants.get(uid) ||
                    (uid === '0' ? this.participants.get(this.sessionCtx.uid) : null);
                if (!p) continue;
                const isSpeaking = Number(v.level || 0) >= 8 && p.micOn;
                if (p.speaking !== isSpeaking) {
                    p.speaking = isSpeaking;
                    changed = true;
                }
                p.volumeLevel = Number(v.level || 0);
            }
            if (changed) {
                this.renderRoster();
                this.renderControls();
            }
        });

        // Live network quality tracking
        client.on('network-quality', (stats) => {
            if (!stats) return;
            this._networkQuality = {
                uplink: Number(stats.uplinkNetworkQuality || 0),
                downlink: Number(stats.downlinkNetworkQuality || 0)
            };
        });

        // Automatic Token Renewal (never switches match App ID!)
        client.on('token-privilege-will-expire', async () => {
            try {
                const renewed = await this.fetchVoiceToken(true);
                if (renewed && renewed.available && renewed.token && this.rtcClient) {
                    await this.rtcClient.renewToken(renewed.token);
                }
            } catch (err) {
                console.warn('[WarLandVoice] Token renewal failed:', err.message);
            }
        });

        client.on('token-privilege-did-expire', async () => {
            if (!this._hasLeftMatch && !this._isConnecting) {
                await this.connectToVoiceChannel(true);
            }
        });

        client.on('connection-state-change', (curState, prevState, reason) => {
            if (curState === 'RECONNECTING') {
                this.showStatusBanner('Reconnecting squad voice...', 'warn');
            } else if (curState === 'CONNECTED' && this.state !== 'CONNECTED') {
                this.state = 'CONNECTED';
                this._reconnectAttempts = 0;
                this.renderControls();
            } else if (
                curState === 'DISCONNECTED' &&
                prevState === 'CONNECTED' &&
                !this._hasLeftMatch &&
                !this._isSwitchingChannel &&
                reason &&
                reason !== 'LEAVE'
            ) {
                this.state = 'OFFLINE';
                this.renderControls();
                this._scheduleReconnect(reason);
            }
        });
    }

    async toggleMicMute() {
        if (this.voiceSecondsRemaining <= 0) {
            this.micMuted = true;
            this.renderControls();
            this.showStatusBanner(
                '🎙️ ভয়েস প্যাক শেষ! গেম খেলে কয়েন জমিয়ে গেম শপ থেকে ভয়েস প্যাক কিনুন। (Earn coins & buy Voice Pack)',
                'warn'
            );
            return;
        }
        if (this.state !== 'CONNECTED' && this.state !== 'CONNECTING') {
            this.micMuted = false;
            this._reconnectAttempts = 0;
            await this.connectToVoiceChannel(false);
            return;
        }
        this.micMuted = !this.micMuted;
        if (!this.micMuted && !this.sessionCtx.micGranted) {
            const ok = await this.requestMicrophonePermission();
            if (!ok) {
                this.micMuted = true;
            }
        }
        // Lazily create & publish localAudioTrack if mic was granted mid-match!
        if (!this.micMuted && this.sessionCtx.micGranted && !this.localAudioTrack && this.state === 'CONNECTED') {
            try {
                await this._ensureLocalAudioTrackPublished(window.AgoraRTC);
            } catch (err) {
                console.warn('[WarLandVoice] Lazy mic publish failed:', err && err.message);
                this.micMuted = true;
            }
        }
        await this._applyMicTrackState();
        this.renderControls();
        this.renderRoster();
    }

    toggleSpeakerMute() {
        this.speakerMuted = !this.speakerMuted;
        for (const track of this.remoteAudioTracks.values()) {
            try {
                track.setVolume(this.speakerMuted ? 0 : 100);
            } catch (_) {}
        }
        this.renderControls();
    }

    async togglePttMode() {
        this.pttEnabled = !this.pttEnabled;
        this.pttHolding = false;
        await this._applyMicTrackState();
        this.renderControls();
        this.renderRoster();
        this.showStatusBanner(
            this.pttEnabled ? 'Push-to-Talk ON (Hold PTT button or V key)' : 'Open Mic mode active',
            'info'
        );
    }

    async setPttHolding(holding) {
        if (!this.pttEnabled) return;
        this.pttHolding = Boolean(holding);
        if (this.pttHolding && !this.micMuted && !this.localAudioTrack && this.state === 'CONNECTED' && this.sessionCtx.micGranted) {
            try { await this._ensureLocalAudioTrackPublished(window.AgoraRTC); } catch (_) {}
        }
        await this._applyMicTrackState();
        const local = this.participants.get(this.sessionCtx.uid);
        if (local) {
            local.speaking = this.pttHolding && !this.micMuted && this.state === 'CONNECTED';
        }
        this.renderControls();
        this.renderRoster();
    }

    async _applyMicTrackState() {
        const shouldTransmit = !this.micMuted && (!this.pttEnabled || this.pttHolding);
        const local = this.participants.get(this.sessionCtx.uid);
        if (local) {
            local.micOn = shouldTransmit;
            if (!shouldTransmit) local.speaking = false;
        }
        if (this.localAudioTrack) {
            try {
                await this.localAudioTrack.setMuted(!shouldTransmit);
            } catch (_) {}
        }
    }

    async toggleChannelScope() {
        if (this._isSwitchingChannel || this._isConnecting) return;
        this.channelScope = this.channelScope === 'SQUAD' ? 'MATCH' : 'SQUAD';
        this.renderControls();

        if (this.state === 'CONNECTED' && this.rtcClient) {
            this._isSwitchingChannel = true;
            try {
                await this._flushConnectedUsage(false);
                if (this.localAudioTrack && Array.isArray(this.rtcClient.localTracks) && this.rtcClient.localTracks.includes(this.localAudioTrack)) {
                    try { await this.rtcClient.unpublish([this.localAudioTrack]); } catch (_) {}
                }
                if (this.rtcClient.connectionState !== 'DISCONNECTED') {
                    await this.rtcClient.leave();
                }
                this.remoteAudioTracks.clear();
                for (const [uid, p] of this.participants.entries()) {
                    if (!p.isLocal) {
                        this.participants.delete(uid);
                        this._disposeRemoteSpeakingSprite(uid);
                    }
                }
                this.state = 'IDLE';
                await this.connectToVoiceChannel(true);
            } catch (err) {
                console.warn('[WarLandVoice] Channel scope switch failed:', err.message);
            } finally {
                this._isSwitchingChannel = false;
            }
        } else {
            this.showStatusBanner(
                `Voice Channel set to ${this.channelScope === 'SQUAD' ? 'SQUAD (4P)' : 'ALL MATCH'}`,
                'info'
            );
        }
    }

    _startUsageHeartbeat() {
        if (this.usageHeartbeatTimer) clearInterval(this.usageHeartbeatTimer);
        this.usageHeartbeatTimer = setInterval(() => {
            if (this.state === 'CONNECTED') {
                this._flushConnectedUsage(false);
            }
        }, 60000);
    }

    async _flushConnectedUsage(sessionEnded, useBeacon = false) {
        if (!this.connectedSinceMs || !this.sessionCtx.matchId || !this.sessionCtx.idToken) return;
        const totalSec = Math.floor((Date.now() - this.connectedSinceMs) / 1000);
        const deltaSec = Math.max(0, totalSec - this.reportedSeconds);
        if (deltaSec <= 0 && !sessionEnded) return;
        this.reportedSeconds = totalSec;

        const endpoint = `${this.sessionCtx.functionsBaseUrl}/reportVoiceUsage`;
        const body = JSON.stringify({
            matchId: this.sessionCtx.matchId,
            connectedSeconds: deltaSec,
            sessionEnded: Boolean(sessionEnded)
        });

        try {
            await fetch(endpoint, {
                method: 'POST',
                keepalive: Boolean(useBeacon),
                headers: {
                    'Content-Type': 'application/json',
                    'Authorization': `Bearer ${this.sessionCtx.idToken}`
                },
                body
            });
        } catch (_) {
            // Non-blocking best-effort reporting
        }
    }

    async leaveMatch(reason = 'EXIT', isUnload = false) {
        if (this._hasLeftMatch) return;
        this._hasLeftMatch = true;

        this._clearReconnectTimer();
        this._stopVoicePackTimer();
        this._flushVoicePackDelta(true);

        if (this.usageHeartbeatTimer) {
            clearInterval(this.usageHeartbeatTimer);
            this.usageHeartbeatTimer = null;
        }

        await this._flushConnectedUsage(true, isUnload);
        this.connectedSinceMs = null;

        try {
            if (this.localAudioTrack) {
                this.localAudioTrack.stop();
                this.localAudioTrack.close();
                this.localAudioTrack = null;
            }
        } catch (_) {}

        try {
            for (const track of this.remoteAudioTracks.values()) {
                track.stop();
            }
            this.remoteAudioTracks.clear();
        } catch (_) {}

        try {
            if (this.rtcClient && this.rtcClient.connectionState !== 'DISCONNECTED') {
                await this.rtcClient.leave();
            }
        } catch (_) {}

        this._disposeLocal3DSpeakingSprite();
        for (const uid of Array.from(this.remoteSpeakingSprites.keys())) {
            this._disposeRemoteSpeakingSprite(uid);
        }
        this.state = 'IDLE';
        this.renderControls();
        this.renderRoster();
    }

    getDiagnostics() {
        return {
            state: this.state,
            channelScope: this.channelScope,
            channelName: this.currentChannelName,
            matchId: this.sessionCtx.matchId,
            connectLatencyMs: this._lastConnectLatencyMs,
            reconnectAttempts: this._reconnectAttempts,
            networkQuality: this._networkQuality,
            participants: this.participants.size,
            micPublished: Boolean(this.localAudioTrack),
            voiceSecondsRemaining: Math.floor(this.voiceSecondsRemaining)
        };
    }

    // -------------------------------------------------------------------------
    // 3D Floating Speaking Indicator Sprite above Character Heads
    // -------------------------------------------------------------------------
    _createSpeakingSpriteTexture() {
        if (this.localSpeakingTex) return this.localSpeakingTex;
        const canvas = document.createElement('canvas');
        canvas.width = 192;
        canvas.height = 64;
        const ctx = canvas.getContext('2d');
        ctx.clearRect(0, 0, 192, 64);

        ctx.fillStyle = 'rgba(6, 78, 59, 0.88)';
        ctx.strokeStyle = '#34D399';
        ctx.lineWidth = 4;
        this._drawRoundRect(ctx, 8, 10, 176, 44, 22);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = '#ECFDF5';
        ctx.font = 'bold 22px sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText('🎙️ SPEAKING', 96, 33);

        this.localSpeakingTex = new THREE.CanvasTexture(canvas);
        return this.localSpeakingTex;
    }

    _attachLocal3DSpeakingSprite() {
        if (!window.THREE || !this.engineRef || !this.engineRef.player || !this.engineRef.player.mesh) return;
        if (this.localSpeakingSprite) return;

        const tex = this._createSpeakingSpriteTexture();
        const mat = new THREE.SpriteMaterial({
            map: tex,
            transparent: true,
            depthTest: false
        });
        const sprite = new THREE.Sprite(mat);
        sprite.scale.set(1.45, 0.48, 1);
        sprite.position.set(0, 2.38, 0);
        sprite.visible = false;

        this.engineRef.player.mesh.add(sprite);
        this.localSpeakingSprite = sprite;
    }

    _disposeRemoteSpeakingSprite(uid) {
        const sprite = this.remoteSpeakingSprites.get(uid);
        if (sprite) {
            if (sprite.parent) sprite.parent.remove(sprite);
            if (sprite.material) sprite.material.dispose();
            this.remoteSpeakingSprites.delete(uid);
        }
    }

    _drawRoundRect(ctx, x, y, w, h, r) {
        const radius = Math.min(r, w / 2, h / 2);
        ctx.beginPath();
        ctx.moveTo(x + radius, y);
        ctx.arcTo(x + w, y, x + w, y + h, radius);
        ctx.arcTo(x + w, y + h, x, y + h, radius);
        ctx.arcTo(x, y + h, x, y, radius);
        ctx.arcTo(x, y, x + w, y, radius);
        ctx.closePath();
    }

    _disposeLocal3DSpeakingSprite() {
        if (this.localSpeakingSprite) {
            if (this.localSpeakingSprite.parent) {
                this.localSpeakingSprite.parent.remove(this.localSpeakingSprite);
            }
            if (this.localSpeakingSprite.material) this.localSpeakingSprite.material.dispose();
            this.localSpeakingSprite = null;
        }
        if (this.localSpeakingTex) {
            this.localSpeakingTex.dispose();
            this.localSpeakingTex = null;
        }
    }

    update3DSpeakingIndicators(dt) {
        this.spritePulsePhase += dt * 7.5;
        const pulse = 1.0 + Math.sin(this.spritePulsePhase) * 0.08;
        const bobY = 2.36 + Math.sin(this.spritePulsePhase * 0.7) * 0.06;

        if (this.localSpeakingSprite) {
            const local = this.participants.get(this.sessionCtx.uid);
            const isSpeakingNow = Boolean(local && local.speaking);
            this.localSpeakingSprite.visible = isSpeakingNow;
            if (isSpeakingNow) {
                this.localSpeakingSprite.scale.set(1.45 * pulse, 0.48 * pulse, 1);
                this.localSpeakingSprite.position.y = bobY;
            }
        }

        // Also update 3D speaking badges above any bound remote online peer avatars
        if (this.engineRef && typeof this.engineRef.getRemotePeerEntities === 'function') {
            const peers = this.engineRef.getRemotePeerEntities();
            for (let i = 0; i < peers.length; i++) {
                const peer = peers[i];
                if (!peer || !peer.mesh || !peer.remoteUid) continue;
                const p = this.participants.get(peer.remoteUid);
                const speaking = Boolean(p && p.speaking && peer.isAlive);
                let spr = this.remoteSpeakingSprites.get(peer.remoteUid);
                if (speaking && !spr && window.THREE) {
                    const mat = new THREE.SpriteMaterial({
                        map: this._createSpeakingSpriteTexture(),
                        transparent: true,
                        depthTest: false
                    });
                    spr = new THREE.Sprite(mat);
                    spr.scale.set(1.45, 0.48, 1);
                    spr.position.set(0, 2.52, 0);
                    peer.mesh.add(spr);
                    this.remoteSpeakingSprites.set(peer.remoteUid, spr);
                }
                if (spr) {
                    spr.visible = speaking;
                    if (speaking) {
                        spr.scale.set(1.45 * pulse, 0.48 * pulse, 1);
                        spr.position.y = bobY + 0.16;
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // HUD Controls & Zero-Thrash Squad Roster Rendering
    // -------------------------------------------------------------------------
    renderControls() {
        const dock = document.getElementById('voiceHudDock');
        const btnMic = document.getElementById('btnVoiceMic');
        const btnSpeaker = document.getElementById('btnVoiceSpeaker');
        const btnChannel = document.getElementById('btnVoiceChannel');
        const btnPttMode = document.getElementById('btnVoicePttMode');
        const btnPttHold = document.getElementById('btnVoicePtt');
        const led = document.getElementById('voiceActivityLed');

        const local = this.participants.get(this.sessionCtx.uid);
        const isSpeaking = Boolean(local && local.speaking);

        if (dock) {
            dock.classList.toggle('voice-connected', this.state === 'CONNECTED');
            dock.classList.toggle('voice-speaking', isSpeaking);
        }
        if (led) {
            led.className = 'voice-led';
            if (isSpeaking) led.classList.add('led-speaking');
            else if (this.state === 'CONNECTED') led.classList.add('led-online');
            else if (this.state === 'CONNECTING') led.classList.add('led-connecting');
            else if (this.state === 'PAUSED_QUOTA') led.classList.add('led-warn');
            else led.classList.add('led-offline');
        }
        if (btnMic) {
            btnMic.textContent = this.micMuted ? '🔇' : '🎙️';
            btnMic.classList.toggle('voice-btn-muted', this.micMuted);
            btnMic.classList.toggle('voice-btn-live', !this.micMuted && this.state === 'CONNECTED');
        }
        if (btnSpeaker) {
            btnSpeaker.textContent = this.speakerMuted ? '🔈' : '🔊';
            btnSpeaker.classList.toggle('voice-btn-muted', this.speakerMuted);
        }
        if (btnChannel) {
            btnChannel.textContent = this.channelScope === 'SQUAD' ? 'SQD' : 'ALL';
            btnChannel.classList.toggle('voice-btn-all', this.channelScope === 'MATCH');
        }
        if (btnPttMode) {
            btnPttMode.textContent = this.pttEnabled ? 'PTT' : 'OPEN';
            btnPttMode.classList.toggle('voice-btn-active', this.pttEnabled);
        }
        if (btnPttHold) {
            btnPttHold.classList.toggle('hidden', !this.pttEnabled);
            btnPttHold.classList.toggle('ptt-holding', this.pttHolding);
        }
        const timerChip = document.getElementById('voicePackTimerChip');
        if (timerChip) {
            const packGlyph = this.voicePackGlyph || '🎙️';
            const packPrefix = this.voicePackLabel ? `${packGlyph} ${this.voicePackLabel} • ` : '⏱️ ';
            if (this.voiceSecondsRemaining > 0) {
                timerChip.textContent = `${packPrefix}${this._formatVoiceClock(this.voiceSecondsRemaining)}`;
                timerChip.classList.remove('voice-pack-empty');
            } else {
                timerChip.textContent = this.voicePackLabel ? `${packGlyph} ${this.voicePackLabel} • 00:00` : '🔒00:00';
                timerChip.classList.add('voice-pack-empty');
            }
        }
    }

    renderRoster() {
        const rosterEl = document.getElementById('voiceSquadRoster');
        if (!rosterEl) return;
        const maxChips = this.channelScope === 'MATCH' ? 8 : 4;
        const list = Array.from(this.participants.values()).slice(0, maxChips);
        const activeUids = new Set();

        for (const p of list) {
            activeUids.add(p.uid);
            let cached = this._rosterNodes.get(p.uid);
            if (!cached) {
                const row = document.createElement('div');
                row.className = 'voice-member-chip';

                const micIcon = document.createElement('span');
                micIcon.className = 'voice-member-mic';

                const nameSpan = document.createElement('span');
                nameSpan.className = 'voice-member-name';

                row.appendChild(micIcon);
                row.appendChild(nameSpan);
                rosterEl.appendChild(row);
                cached = { row, micIcon, nameSpan };
                this._rosterNodes.set(p.uid, cached);
            }
            cached.row.classList.toggle('is-speaking', Boolean(p.speaking));
            const nextIcon = !p.micOn ? '🔇' : (p.speaking ? '🔊' : '🎙️');
            if (cached.micIcon.textContent !== nextIcon) {
                cached.micIcon.textContent = nextIcon;
            }
            const nextName = p.isLocal ? `${p.name} (You)` : p.name;
            if (cached.nameSpan.textContent !== nextName) {
                cached.nameSpan.textContent = nextName;
            }
        }

        // Remove stale participant DOM chips only when someone actually leaves
        for (const [uid, cached] of this._rosterNodes.entries()) {
            if (!activeUids.has(uid)) {
                if (cached.row.parentNode === rosterEl) {
                    rosterEl.removeChild(cached.row);
                }
                this._rosterNodes.delete(uid);
            }
        }
    }

    showStatusBanner(message, tone = 'info') {
        const el = document.getElementById('voiceStatusBanner');
        if (!el) return;
        el.textContent = message;
        el.className = `voice-status-banner tone-${tone}`;
        el.classList.remove('hidden');
        clearTimeout(this._bannerTimeout);
        this._bannerTimeout = setTimeout(() => {
            el.classList.add('hidden');
        }, 4200);
    }
}

window.warLandVoice = new WarLandVoiceChatController();
