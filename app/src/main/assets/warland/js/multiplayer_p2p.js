// War Land 3D - Online & Local P2P Room Sync, Real-Time Emote Bus & Spectator Camera

class MultiplayerP2p {
    constructor() {
        this.roomCode = null;
        this.isHost = false;
        this.peers = [];
        this.spectateIndex = 0;
        this.isSpectating = false;

        // Real-time Emote Sync Bus (Firestore via AndroidBridge + BroadcastChannel fallback)
        this.localInstanceId = 'wl_' + Math.random().toString(36).slice(2, 10);
        this.seenEmoteIds = new Set();
        this.emoteChannel = null;
        this._initEmoteSyncChannel();
    }

    _initEmoteSyncChannel() {
        try {
            if (typeof BroadcastChannel !== 'undefined') {
                this.emoteChannel = new BroadcastChannel('warland_emote_sync');
                this.emoteChannel.onmessage = (evt) => {
                    const data = evt && evt.data;
                    if (!data || data.type !== 'PLAYER_EMOTE') return;
                    if (data.instanceId === this.localInstanceId) return;
                    this.receiveRemoteEmote(data);
                };
            }
        } catch (_) {}
    }

    broadcastEmote(emoteId, glyph, senderName, senderUid) {
        const animSys = window.animationSystem;
        const firestoreEmoji = (animSys && typeof animSys.emoteToFirestoreEmoji === 'function')
            ? animSys.emoteToFirestoreEmoji(emoteId, glyph)
            : (glyph || '👏');
        const eventId = `${this.localInstanceId}_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`;
        this._rememberEmoteId(eventId);

        const payload = {
            type: 'PLAYER_EMOTE',
            id: eventId,
            instanceId: this.localInstanceId,
            roomCode: this.roomCode || (window.warLandVoice && window.warLandVoice.sessionCtx && window.warLandVoice.sessionCtx.matchId) || '',
            senderUid: senderUid || (window.warLandVoice && window.warLandVoice.sessionCtx && window.warLandVoice.sessionCtx.uid) || this.localInstanceId,
            senderName: senderName || window.playerIgn || 'Warrior_Pro',
            emoteId: emoteId,
            glyph: glyph || firestoreEmoji,
            firestoreEmoji: firestoreEmoji,
            timestamp: Date.now()
        };

        // 1. Real-time Online Firestore Room Broadcast via Android Bridge
        if (window.AndroidBridge && typeof window.AndroidBridge.onPlayerEmote === 'function') {
            try {
                window.AndroidBridge.onPlayerEmote(payload.emoteId, payload.firestoreEmoji);
            } catch (err) {
                console.warn('[MultiplayerP2p] AndroidBridge.onPlayerEmote failed:', err && err.message);
            }
        }

        // 2. Local cross-tab / P2P BroadcastChannel sync
        if (this.emoteChannel) {
            try {
                this.emoteChannel.postMessage(payload);
            } catch (_) {}
        }
        return payload;
    }

    receiveRemoteEmote(payload) {
        if (!payload) return false;
        const id = payload.id || `${payload.senderUid || 'remote'}_${payload.emoteId || payload.glyph}_${payload.timestamp || 0}`;
        if (this.seenEmoteIds.has(id)) return false;
        this._rememberEmoteId(id);

        if (window.gameEngine && typeof window.gameEngine.handleRemotePlayerEmote === 'function') {
            window.gameEngine.handleRemotePlayerEmote(payload);
            return true;
        }
        return false;
    }

    _rememberEmoteId(id) {
        this.seenEmoteIds.add(id);
        if (this.seenEmoteIds.size > 80) {
            const first = this.seenEmoteIds.values().next().value;
            this.seenEmoteIds.delete(first);
        }
    }

    createLocalRoom() {
        this.roomCode = `WAR-${Math.floor(1000 + Math.random() * 9000)}`;
        this.isHost = true;
        this.peers = [
            { id: 'host', name: window.playerIgn || 'Player (Host)', isHost: true }
        ];

        console.log(`[P2P] Local Room created: ${this.roomCode}`);
        if (window.hud) {
            window.hud.addKillFeedEntry("System", `Room ${this.roomCode} Ready on Local Wi-Fi / Hotspot!`);
        }
        return this.roomCode;
    }

    joinLocalRoom(code) {
        this.roomCode = code.toUpperCase().trim();
        this.isHost = false;
        console.log(`[P2P] Joined Local Room ${this.roomCode}`);
        if (window.hud) {
            window.hud.addKillFeedEntry("System", `Connected to Host: ${this.roomCode}`);
        }
        return true;
    }

    startSpectating(livingBots) {
        this.isSpectating = true;
        this.spectateIndex = 0;
        const banner = document.getElementById('spectateBanner');
        if (banner) {
            banner.classList.remove('hidden');
            this.updateSpectateUi(livingBots);
        }
    }

    nextSpectateTarget(livingBots) {
        if (!livingBots || livingBots.length === 0) return null;
        this.spectateIndex = (this.spectateIndex + 1) % livingBots.length;
        this.updateSpectateUi(livingBots);
        return livingBots[this.spectateIndex];
    }

    prevSpectateTarget(livingBots) {
        if (!livingBots || livingBots.length === 0) return null;
        this.spectateIndex = (this.spectateIndex - 1 + livingBots.length) % livingBots.length;
        this.updateSpectateUi(livingBots);
        return livingBots[this.spectateIndex];
    }

    updateSpectateUi(livingBots) {
        const target = livingBots[this.spectateIndex];
        const nameEl = document.getElementById('spectateTargetName');
        if (nameEl && target) {
            nameEl.textContent = `Spectating: ${target.name} (HP: ${target.hp}/100)`;
        }
    }
}

window.MultiplayerP2p = MultiplayerP2p;
