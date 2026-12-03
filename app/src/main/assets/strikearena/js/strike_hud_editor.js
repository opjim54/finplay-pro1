/**
 * FynPlay Strike Arena — Responsive Custom HUD Editor (v2) & Net/Voice Bridge
 * Supports Right-Handed, Left-Handed, and 4-Finger Claw Pro presets, drag-repositioning,
 * viewport-aware scaling, layout sanitization, and Bluetooth/Firestore/Voice state sync.
 */
window.StrikeHudEditor = (function () {
  'use strict';

  const STORAGE_KEY = 'finplay_strike_hud_profiles_v2';

  const RIGHT_HANDED_PRESET = {
    'hud-move-stick': { anchorX: 'left', x: 24, anchorY: 'bottom', y: 24, scale: 1.0 },
    'hud-jump-btn': { anchorX: 'left', x: 162, anchorY: 'bottom', y: 30, scale: 1.0 },
    'hud-aim-stick': { anchorX: 'right', x: 26, anchorY: 'bottom', y: 24, scale: 1.0 },
    'hud-jetpack-btn': { anchorX: 'right', x: 170, anchorY: 'bottom', y: 32, scale: 1.0 },
    'hud-grenade-btn': { anchorX: 'right', x: 34, anchorY: 'bottom', y: 172, scale: 1.0 },
    'hud-reload-btn': { anchorX: 'right', x: 168, anchorY: 'bottom', y: 112, scale: 0.96 },
    'hud-swap-btn': { anchorX: 'right', x: 106, anchorY: 'bottom', y: 168, scale: 0.96 },
    'hud-melee-btn': { anchorX: 'right', x: 242, anchorY: 'bottom', y: 38, scale: 0.95 },
    'hud-scope-btn': { anchorX: 'right', x: 242, anchorY: 'bottom', y: 112, scale: 0.96 },
    'hud-equip-btn': { anchorX: 'left', x: 166, anchorY: 'bottom', y: 112, scale: 1.0 }
  };

  const LEFT_HANDED_PRESET = {
    'hud-aim-stick': { anchorX: 'left', x: 26, anchorY: 'bottom', y: 24, scale: 1.0 },
    'hud-jetpack-btn': { anchorX: 'left', x: 170, anchorY: 'bottom', y: 32, scale: 1.0 },
    'hud-grenade-btn': { anchorX: 'left', x: 34, anchorY: 'bottom', y: 172, scale: 1.0 },
    'hud-reload-btn': { anchorX: 'left', x: 168, anchorY: 'bottom', y: 112, scale: 0.96 },
    'hud-swap-btn': { anchorX: 'left', x: 106, anchorY: 'bottom', y: 168, scale: 0.96 },
    'hud-melee-btn': { anchorX: 'left', x: 242, anchorY: 'bottom', y: 38, scale: 0.95 },
    'hud-scope-btn': { anchorX: 'left', x: 242, anchorY: 'bottom', y: 112, scale: 0.96 },
    'hud-move-stick': { anchorX: 'right', x: 24, anchorY: 'bottom', y: 24, scale: 1.0 },
    'hud-jump-btn': { anchorX: 'right', x: 162, anchorY: 'bottom', y: 30, scale: 1.0 },
    'hud-equip-btn': { anchorX: 'right', x: 166, anchorY: 'bottom', y: 112, scale: 1.0 }
  };

  const CLAW_PRO_PRESET = {
    'hud-move-stick': { anchorX: 'left', x: 24, anchorY: 'bottom', y: 22, scale: 0.96 },
    'hud-jump-btn': { anchorX: 'left', x: 34, anchorY: 'top', y: 92, scale: 0.98 },
    'hud-melee-btn': { anchorX: 'left', x: 114, anchorY: 'top', y: 92, scale: 0.94 },
    'hud-equip-btn': { anchorX: 'left', x: 160, anchorY: 'bottom', y: 42, scale: 0.96 },
    'hud-aim-stick': { anchorX: 'right', x: 24, anchorY: 'bottom', y: 22, scale: 0.98 },
    'hud-jetpack-btn': { anchorX: 'right', x: 166, anchorY: 'bottom', y: 28, scale: 0.98 },
    'hud-scope-btn': { anchorX: 'right', x: 28, anchorY: 'top', y: 152, scale: 0.96 },
    'hud-grenade-btn': { anchorX: 'right', x: 106, anchorY: 'top', y: 152, scale: 0.96 },
    'hud-reload-btn': { anchorX: 'right', x: 166, anchorY: 'bottom', y: 108, scale: 0.92 },
    'hud-swap-btn': { anchorX: 'right', x: 238, anchorY: 'bottom', y: 34, scale: 0.92 }
  };

  let editing = false;
  let currentLayout = loadSavedLayout();

  function getResponsiveScaleFactor() {
    const w = Math.max(320, window.innerWidth || 840);
    const h = Math.max(240, window.innerHeight || 412);
    const base = Math.min(w / 840, h / 412);
    return Math.max(0.76, Math.min(1.22, Number.isFinite(base) ? base : 1.0));
  }

  function sanitizeLayout(rawLayout) {
    const safe = {};
    const base = RIGHT_HANDED_PRESET;
    const src = rawLayout && typeof rawLayout === 'object' ? rawLayout : base;
    Object.keys(base).forEach(function (id) {
      const def = base[id];
      const item = src[id] && typeof src[id] === 'object' ? src[id] : def;
      const maxX = Math.max(120, (window.innerWidth || 840) - 70);
      const maxY = Math.max(90, (window.innerHeight || 412) - 70);
      safe[id] = {
        anchorX: item.anchorX === 'right' ? 'right' : 'left',
        anchorY: item.anchorY === 'top' ? 'top' : 'bottom',
        x: Math.max(8, Math.min(maxX, Number.isFinite(Number(item.x)) ? Number(item.x) : def.x)),
        y: Math.max(8, Math.min(maxY, Number.isFinite(Number(item.y)) ? Number(item.y) : def.y)),
        scale: Math.max(0.70, Math.min(1.35, Number.isFinite(Number(item.scale)) ? Number(item.scale) : def.scale))
      };
    });
    return safe;
  }

  function loadSavedLayout() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        return sanitizeLayout(JSON.parse(raw));
      }
    } catch (_) {}
    return sanitizeLayout(RIGHT_HANDED_PRESET);
  }

  function saveLayout() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(currentLayout));
    } catch (_) {}
  }

  function applyLayoutToDom() {
    const factor = getResponsiveScaleFactor();
    Object.keys(currentLayout).forEach(function (id) {
      const el = document.getElementById(id);
      const cfg = currentLayout[id];
      if (!el || !cfg) return;
      el.style.left = cfg.anchorX === 'left' ? Math.round(cfg.x * factor) + 'px' : 'auto';
      el.style.right = cfg.anchorX === 'right' ? Math.round(cfg.x * factor) + 'px' : 'auto';
      el.style.top = cfg.anchorY === 'top' ? Math.round(cfg.y * factor) + 'px' : 'auto';
      el.style.bottom = cfg.anchorY === 'bottom' ? Math.round(cfg.y * factor) + 'px' : 'auto';
      const finalScale = Math.max(0.72, Math.min(1.28, (cfg.scale || 1.0) * factor));
      el.style.transform = 'scale(' + finalScale.toFixed(3) + ')';
      el.style.transformOrigin = (cfg.anchorY === 'top' ? 'top ' : 'bottom ') + cfg.anchorX;
    });
  }

  function applyPreset(mode) {
    const key = String(mode || 'RIGHT').toUpperCase();
    const chosen = key === 'LEFT'
      ? LEFT_HANDED_PRESET
      : key === 'CLAW'
        ? CLAW_PRO_PRESET
        : RIGHT_HANDED_PRESET;
    currentLayout = sanitizeLayout(chosen);
    saveLayout();
    applyLayoutToDom();
    if (window.StrikeAudio) window.StrikeAudio.play('ui_click', 'sfx');
  }

  function setEditing(on) {
    editing = !!on;
    const hudLayer = document.getElementById('combat-hud-layer');
    const toolbar = document.getElementById('hud-editor-toolbar');
    const pauseModal = document.getElementById('pause-modal');
    if (hudLayer) {
      hudLayer.classList.toggle('hud-editing-active', editing);
      if (editing) hudLayer.style.display = 'block';
    }
    if (toolbar) toolbar.style.display = editing ? 'flex' : 'none';
    if (editing && pauseModal) pauseModal.style.display = 'none';
  }

  function toggleEditMode() {
    setEditing(!editing);
  }

  function isEditing() {
    return editing;
  }

  function bindDragForControls() {
    Object.keys(RIGHT_HANDED_PRESET).forEach(function (id) {
      const el = document.getElementById(id);
      if (!el) return;
      let dragging = false;
      let startX = 0;
      let startY = 0;
      let baseRect = null;

      el.addEventListener('pointerdown', function (e) {
        if (!editing) return;
        e.preventDefault();
        e.stopPropagation();
        dragging = true;
        startX = e.clientX;
        startY = e.clientY;
        baseRect = el.getBoundingClientRect();
        try { el.setPointerCapture(e.pointerId); } catch (_) {}
      });

      el.addEventListener('pointermove', function (e) {
        if (!editing || !dragging || !baseRect) return;
        e.preventDefault();
        const factor = getResponsiveScaleFactor();
        const dx = e.clientX - startX;
        const dy = e.clientY - startY;
        const nextLeft = Math.max(8, Math.min(window.innerWidth - baseRect.width - 8, baseRect.left + dx));
        const nextTop = Math.max(46, Math.min(window.innerHeight - baseRect.height - 8, baseRect.top + dy));
        const cfg = currentLayout[id] || { anchorX: 'left', anchorY: 'bottom', x: 24, y: 24, scale: 1.0 };
        cfg.anchorX = 'left';
        cfg.anchorY = 'top';
        cfg.x = Math.round(nextLeft / factor);
        cfg.y = Math.round(nextTop / factor);
        currentLayout[id] = cfg;
        applyLayoutToDom();
      });

      const endDrag = function () {
        if (!dragging) return;
        dragging = false;
        saveLayout();
      };
      el.addEventListener('pointerup', endDrag);
      el.addEventListener('pointercancel', endDrag);
    });
  }

  function init() {
    currentLayout = sanitizeLayout(currentLayout);
    applyLayoutToDom();
    bindDragForControls();
    window.addEventListener('resize', function () {
      currentLayout = sanitizeLayout(currentLayout);
      applyLayoutToDom();
    });
  }

  return {
    RIGHT_HANDED_PRESET,
    LEFT_HANDED_PRESET,
    CLAW_PRO_PRESET,
    getResponsiveScaleFactor,
    sanitizeLayout,
    applyPreset,
    setEditing,
    toggleEditMode,
    isEditing,
    init
  };
})();

/**
 * FynPlay Strike Arena — Native Bluetooth / Firestore Online Sync & Voice Chat Adapter
 */
window.StrikeNetVoice = (function () {
  'use strict';

  const voiceState = {
    isJoined: false,
    isMicMuted: false,
    isSpeakerMuted: false,
    pttActive: false,
    scope: 'TEAM',
    remainingSec: 1800
  };

  let config = {
    playerId: 'p_local',
    playerName: 'Commando',
    roomCode: 'STRK6P',
    onVoiceStateChanged: null,
    onRemoteNetworkPacket: null
  };

  function emitVoiceUi() {
    if (typeof config.onVoiceStateChanged === 'function') {
      config.onVoiceStateChanged(Object.assign({}, voiceState));
    }
  }

  function init(opts) {
    opts = opts || {};
    config.playerId = opts.playerId || config.playerId;
    config.playerName = opts.playerName || config.playerName;
    config.roomCode = opts.roomCode || config.roomCode;
    config.onVoiceStateChanged = opts.onVoiceStateChanged || null;
    config.onRemoteNetworkPacket = opts.onRemoteNetworkPacket || null;
    if (typeof opts.voiceSeconds === 'number') {
      voiceState.remainingSec = Math.max(0, opts.voiceSeconds);
    }
    emitVoiceUi();
  }

  function setRoomCode(roomCode, teamNum) {
    if (roomCode) config.roomCode = roomCode;
    voiceState.scope = teamNum === 0 ? 'ALL' : 'TEAM';
    emitVoiceUi();
  }

  function toggleMic() {
    if (!voiceState.isJoined && window.AndroidStrike && window.AndroidStrike.requestMicPermission) {
      window.AndroidStrike.requestMicPermission();
    }
    if (!voiceState.isJoined) {
      voiceState.isJoined = true;
      voiceState.isMicMuted = false;
    } else {
      voiceState.isMicMuted = !voiceState.isMicMuted;
    }
    emitVoiceUi();
  }

  function toggleSpeaker() {
    voiceState.isSpeakerMuted = !voiceState.isSpeakerMuted;
    emitVoiceUi();
  }

  function setPttPressed(pressed) {
    voiceState.pttActive = !!pressed;
    if (pressed && !voiceState.isJoined) {
      if (window.AndroidStrike && window.AndroidStrike.requestMicPermission) {
        window.AndroidStrike.requestMicPermission();
      }
      voiceState.isJoined = true;
    }
    emitVoiceUi();
  }

  function isLocalSpeaking() {
    return voiceState.pttActive || (voiceState.isJoined && !voiceState.isMicMuted);
  }

  function broadcastPlayerState(mode, state) {
    if (!state) return;
    try {
      const json = JSON.stringify(state);
      if (mode === 'BLUETOOTH' && window.AndroidStrike && window.AndroidStrike.sendBluetoothPacket) {
        window.AndroidStrike.sendBluetoothPacket('STATE', json);
      } else if ((mode === 'ONLINE' || mode === 'TOURNAMENT') && window.AndroidStrike && window.AndroidStrike.sendOnlineState) {
        window.AndroidStrike.sendOnlineState(json);
      }
    } catch (_) {}
  }

  function receivePacketFromHost(transport, rawPayload) {
    if (!rawPayload || typeof config.onRemoteNetworkPacket !== 'function') return;
    try {
      const parsed = typeof rawPayload === 'string' ? JSON.parse(rawPayload) : rawPayload;
      config.onRemoteNetworkPacket(transport, parsed);
    } catch (_) {}
  }

  return {
    init,
    setRoomCode,
    toggleMic,
    toggleSpeaker,
    setPttPressed,
    isLocalSpeaking,
    broadcastPlayerState,
    receivePacketFromHost
  };
})();
