/**
 * FynPlay Strike Arena — Main 2D Jetpack Shooter Engine (60 FPS Canvas + Multi-Touch + AI + 6-Player Sync)
 *
 * Implements:
 * - 60Hz 2D Jetpack & Platform Physics (gravity, horizontal acceleration, friction, jump, crouch,
 *   jetpack thrust, fuel consumption & recovery, knockback, explosion force, wall/ceiling/platform collision).
 * - All 21 Weapons across 9 Categories + Frag/Plasma Grenades + Combat Knife/Machete Melee.
 * - All 7 Multi-Level Maps with Parallax Sky/Mountain/Foliage layers, Minimap, and Pickup Respawners.
 * - Up to 6 Concurrent Players (Free For All, 3v3 Team Deathmatch, Practice, Survival Waves,
 *   Bluetooth 6P Custom Match, Online 6P Match, and Play & Earn Tournament Mode).
 * - Intelligent AI Bots (Easy, Medium, Hard) with jetpack flight navigation, weapon pickups,
 *   cover usage, and grenade throwing.
 */
window.StrikeGameEngine = (function () {
  'use strict';

  const GRAVITY = 720;
  const GRENADE_GRAVITY = 820;
  const JETPACK_THRUST = -1040;
  const MAX_FALL_SPEED = 460;
  const MAX_RISE_SPEED = -335;
  const MOVE_SPEED = 185;
  const JUMP_VELOCITY = -370;
  const PLAYER_HALF_W = 14;
  const PLAYER_HALF_H = 26;
  const FIXED_DT = 1 / 60;
  const MAX_ACCUM_DT = 0.10;
  const MAX_PARTICLES = 240;

  let canvas = null;
  let ctx = null;
  let previewCanvas = null;
  let previewCtx = null;

  let isRunning = false;
  let isPaused = false;
  let lastFrameMs = 0;
  let physicsAccumulator = 0;
  let elapsedSec = 0;
  let initialized = false;

  // Match Config
  const matchConfig = {
    mode: 'FFA', // 'FFA' | 'TDM' | 'PRACTICE' | 'SURVIVAL' | 'BLUETOOTH' | 'ONLINE' | 'TOURNAMENT'
    mapId: 'jungle_battlefield',
    maxPlayers: 6,
    botDifficulty: 'NOOB', // 'NOOB' | 'EASY' | 'MEDIUM' | 'HARD'
    matchDurationSec: 210,
    killTarget: 15,
    roomCode: 'STRK6P',
    entryFee: 0,
    prizePool: 0
  };

  let timeRemainingSec = 210;
  let survivalWave = 1;
  let screenShake = 0;
  let scopeZoomActive = false;
  let camera = { x: 0, y: 0, zoom: 1.0, lookX: 0, lookY: 0 };
  let _cachedSkyGrad = null;
  let _cachedSkyKey = '';
  let _cachedVigGrad = null;
  let _cachedVigKey = '';

  // Saved Player Loadout & Appearance
  let localLoadout = loadSavedLoadout();
  let localPlayerId = 'p_local';
  let localPlayerName = 'Commando';
  let localNameChangeCards = 0;
  let totalCareerKills = parseInt(localStorage.getItem('strike_arena_total_kills') || '0', 10) || 0;
  // Career XP drives the Mini Militia rank ladder (migrates old kill-only progress at 12 XP / kill)
  let careerXp = (function () {
    const raw = localStorage.getItem('strike_arena_career_xp');
    if (raw !== null) return Math.max(0, parseInt(raw, 10) || 0);
    return totalCareerKills * 12;
  })();
  const BASE_CAMERA_ZOOM = 0.84; // wider Mini Militia battlefield view
  function saveCareerXp() {
    try { localStorage.setItem('strike_arena_career_xp', String(careerXp)); } catch (_) {}
  }
  function pushRankToApp() {
    try {
      if (window.AndroidStrike && window.AndroidStrike.onRankProgress && window.StrikeArsenal) {
        const r = window.StrikeArsenal.getPlayerRank(careerXp);
        window.AndroidStrike.onRankProgress(careerXp, r.current.level, r.current.title, totalCareerKills);
      }
    } catch (_) {}
  }
  function computeMatchXp(p, placement, isVictory) {
    if (!p) return 0;
    let xp = 15;                                   // played the match
    xp += (p.kills || 0) * 10;                     // every kill
    xp += Math.floor(Math.max(0, p.score || 0) / 10);
    if (isVictory) xp += 60;
    else if (placement <= 3) xp += 30;
    if ((p.kills || 0) >= 5 && (p.deaths || 0) === 0) xp += 40; // flawless
    return Math.max(0, Math.round(xp));
  }

  // Active World Entities & Precomputed Environmental Boundaries
  let currentMap = null;
  let mapBounds = { left: 70, right: 3530, top: 70, bottom: 1760 };
  let interiorPlatforms = [];
  let mapPatterns = null;
  let players = [];
  let bullets = [];
  let grenades = [];
  let particles = [];
  let explosionRings = [];
  let explosionFlashes = [];
  let pickups = [];
  let droppedLoot = [];
  let supplyDrops = [];
  let gasClouds = [];
  let supplyDropTimer = 11.0;
  let nearbyLootItem = null;
  let killFeed = [];
  let floatingTexts = [];

  // Dual-Stick & Button Input State
  const input = {
    moveX: 0,
    moveY: 0,
    aimX: 1,
    aimY: 0,
    aimActive: false,
    firing: false,
    jetpack: false,
    jumpPressed: false,
    crouch: false
  };

  let netBroadcastTimer = 0;

  function loadSavedLoadout() {
    try {
      const raw = localStorage.getItem('fynplay_strike_loadout_v1');
      if (raw) {
        const parsed = JSON.parse(raw);
        return Object.assign({}, window.StrikeArsenal.DEFAULT_LOADOUT, parsed, {
          appearance: Object.assign(
            {},
            window.StrikeArsenal.DEFAULT_LOADOUT.appearance,
            parsed.appearance || {}
          )
        });
      }
    } catch (_) {}
    return JSON.parse(JSON.stringify(window.StrikeArsenal.DEFAULT_LOADOUT));
  }

  function saveLoadout() {
    try {
      localStorage.setItem('fynplay_strike_loadout_v1', JSON.stringify(localLoadout));
    } catch (_) {}
    renderCustomizationPreview();
  }

  function resetTransientInputs() {
    input.moveX = 0;
    input.moveY = 0;
    input.aimActive = false;
    input.firing = false;
    input.jetpack = false;
    input.jumpPressed = false;
    input.crouch = false;
  }

  function computeMapBounds(map) {
    const bounds = {
      left: 70,
      right: (map && map.width ? map.width : 3600) - 70,
      top: 70,
      bottom: (map && map.height ? map.height : 1900) - 140
    };
    const interior = [];
    if (map && Array.isArray(map.platforms)) {
      for (let i = 0; i < map.platforms.length; i++) {
        const pl = map.platforms[i];
        if (pl.type === 'ceiling' && pl.y === 0 && pl.w >= map.width - 10) {
          bounds.top = Math.max(bounds.top, pl.y + pl.h);
        } else if (pl.type === 'ground' && pl.w >= map.width - 10) {
          bounds.bottom = Math.min(bounds.bottom, pl.y);
        } else if (pl.type === 'wall' && pl.x === 0 && pl.h >= map.height - 10) {
          bounds.left = Math.max(bounds.left, pl.x + pl.w);
        } else if (pl.type === 'wall' && pl.x + pl.w >= map.width - 10 && pl.h >= map.height - 10) {
          bounds.right = Math.min(bounds.right, pl.x);
        } else {
          interior.push(pl);
        }
      }
    }
    mapBounds = bounds;
    interiorPlatforms = interior;
  }

  function init(bootData) {
    if (initialized) return;
    initialized = true;
    bootData = bootData || {};
    localPlayerId = bootData.playerId || 'p_' + Math.floor(1000 + Math.random() * 8999);
    localPlayerName = bootData.playerName || localStorage.getItem('fynplay_custom_player_name') || 'Commando';
    if (typeof bootData.nameChangeCards === 'number') {
      localNameChangeCards = bootData.nameChangeCards;
    }
    if (bootData.roomCode) matchConfig.roomCode = bootData.roomCode;
    if (bootData.mode) matchConfig.mode = bootData.mode;
    // App is the source of truth across reinstalls / devices: keep the higher of app & local XP
    if (typeof bootData.careerXp === 'number' && bootData.careerXp > careerXp) {
      careerXp = Math.floor(bootData.careerXp);
      saveCareerXp();
    }
    if (typeof bootData.careerKills === 'number' && bootData.careerKills > totalCareerKills) {
      totalCareerKills = Math.floor(bootData.careerKills);
    }
    setTimeout(pushRankToApp, 400);

    canvas = document.getElementById('strike-battle-canvas');
    ctx = canvas.getContext('2d');
    previewCanvas = document.getElementById('customizer-preview-canvas');
    if (previewCanvas) {
      previewCtx = previewCanvas.getContext('2d');
    }

    resizeCanvas();
    window.addEventListener('resize', resizeCanvas);
    document.addEventListener('visibilitychange', function () {
      lastFrameMs = 0;
      physicsAccumulator = 0;
      if (document.hidden) resetTransientInputs();
    });
    window.addEventListener('blur', function () {
      lastFrameMs = 0;
      physicsAccumulator = 0;
      resetTransientInputs();
    });

    window.StrikeAudio.init();
    window.StrikeHudEditor.init();
    window.StrikeNetVoice.init({
      playerId: localPlayerId,
      playerName: localPlayerName,
      roomCode: matchConfig.roomCode,
      voiceSeconds: bootData.voiceSeconds || 1800,
      onVoiceStateChanged: handleVoiceUiUpdate,
      onRemoteNetworkPacket: handleRemoteNetworkPacket
    });

    bindTouchControls();
    bindKeyboardFallback();
    populateUiMenus();
    syncPlayerNameUi();
    syncMiniMilitiaStepperLabels();
    renderCustomizationPreview();

    requestAnimationFrame(gameLoop);
  }

  let renderDprCap = 1.5;
  let perfEma = 1 / 60, perfAcc = 0;
  function adaptRenderScale(frameDt) {
    perfEma = perfEma * 0.94 + Math.min(0.1, frameDt) * 0.06;
    perfAcc += frameDt;
    if (perfAcc < 2.5) return;
    perfAcc = 0;
    const devDpr = Math.min(1.5, window.devicePixelRatio || 1);
    let cap = renderDprCap;
    if (perfEma > 1 / 47 && cap > 1) cap = Math.max(1, cap - 0.25);
    else if (perfEma < 1 / 58 && cap < 1.5 && cap < devDpr) cap = Math.min(1.5, cap + 0.25);
    if (cap !== renderDprCap) { renderDprCap = cap; resizeCanvas(); }
  }

  function resizeCanvas() {
    if (!canvas) return;
    const dpr = Math.min(renderDprCap, 1.5, window.devicePixelRatio || 1);
    canvas.width = Math.floor(window.innerWidth * dpr);
    canvas.height = Math.floor(window.innerHeight * dpr);
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  // ---- ENTITY CREATION ----
  function createSoldier(opts) {
    const primaryWep = window.StrikeArsenal.getWeapon(opts.primaryWeapon || 'ar_strike');
    const secondaryWep = window.StrikeArsenal.getWeapon(opts.secondaryWeapon || 'pistol_dual');
    return {
      id: opts.id,
      name: opts.name || 'Soldier',
      rankLevel: opts.rankLevel || 1,
      isLocal: !!opts.isLocal,
      isBot: !!opts.isBot,
      botDifficulty: opts.botDifficulty || 'MEDIUM',
      team: opts.team || 0, // 0=FFA, 1=Red, 2=Blue
      x: opts.x || 400,
      y: opts.y || 600,
      vx: 0,
      vy: 0,
      aimAngle: opts.team === 2 ? Math.PI : 0,
      hp: 100,
      maxHp: 100,
      shield: opts.isLocal ? 25 : 0,
      fuel: 100,
      maxFuel: 100,
      jetpacking: false,
      onGround: false,
      crouching: false,
      weaponSlots: [primaryWep.id, secondaryWep.id, opts.meleeWeapon || 'melee_machete'],
      activeSlotIndex: 0,
      weaponId: primaryWep.id,
      magAmmo: {
        0: primaryWep.magSize,
        1: secondaryWep.magSize,
        2: 999
      },
      reserveAmmo: {
        0: primaryWep.reserveAmmo,
        1: secondaryWep.reserveAmmo,
        2: 999
      },
      grenadeType: opts.grenadeType || 'frag',
      grenadeCount: 3,
      reloadTimerMs: 0,
      fireCooldownMs: 0,
      muzzleFlashTimer: 0,
      recoilKick: 0,
      hitFlashTimer: 0,
      respawnTimerSec: 0,
      invulnerableTimerSec: 1.5,
      speedBoostTimer: 0,
      damageBoostTimer: 0,
      animState: 'IDLE',
      kills: 0,
      deaths: 0,
      assists: 0,
      score: 0,
      streak: 0,
      scoped: false,
      laserLen: 460,
      isSpeaking: false,
      appearance: opts.appearance || JSON.parse(JSON.stringify(localLoadout.appearance)),
      aiState: {
        targetId: null,
        thinkTimer: 0,
        strafeDir: 1,
        wantJetpack: false,
        grenadeCooldown: 4.0
      }
    };
  }

  // ---- START MATCH ----
  function startMatch(customOpts) {
    customOpts = customOpts || {};
    if (customOpts.mode) matchConfig.mode = customOpts.mode;
    if (customOpts.mapId) matchConfig.mapId = customOpts.mapId;
    if (customOpts.botDifficulty) matchConfig.botDifficulty = customOpts.botDifficulty;
    if (customOpts.maxPlayers) matchConfig.maxPlayers = Math.min(6, Math.max(2, customOpts.maxPlayers));
    if (customOpts.roomCode) matchConfig.roomCode = customOpts.roomCode;

    window.StrikeAudio.play('ui_click', 'sfx');
    currentMap = window.StrikeMaps.getMap(matchConfig.mapId);
    computeMapBounds(currentMap);
    mapPatterns = buildMapPatterns(currentMap);
    timeRemainingSec = matchConfig.matchDurationSec;
    survivalWave = 1;
    lastFrameMs = 0;
    physicsAccumulator = 0;
    scopeZoomActive = false;
    screenShake = 0;
    camera.lookX = 0;
    camera.lookY = 0;
    _cachedSkyKey = '';
    bullets = [];
    grenades = [];
    particles = [];
    explosionRings = [];
    explosionFlashes = [];
    droppedLoot = [];
    supplyDrops = [];
    gasClouds = [];
    supplyDropTimer = 10.5;
    nearbyLootItem = null;
    killFeed = [];
    floatingTexts = [];
    players = [];

    // Initialize map pickups
    pickups = (currentMap.pickups || []).map(function (p, idx) {
      return {
        id: 'pk_' + idx,
        x: p.x,
        y: p.y,
        type: p.type,
        weaponId: p.weaponId || 'hvy_rpg',
        active: true,
        respawnTimerMs: 0
      };
    });

    const isTeamMode = matchConfig.mode === 'TDM';
    const sp0 = currentMap.spawns[0] || { x: 300, y: 900 };

    // 1. Local Player
    const localSoldier = createSoldier({
      rankLevel: window.StrikeArsenal.getPlayerRank(careerXp).current.level,
      id: localPlayerId,
      name: localPlayerName,
      isLocal: true,
      isBot: false,
      team: isTeamMode ? 1 : 0,
      x: sp0.x,
      y: sp0.y,
      primaryWeapon: localLoadout.primaryWeapon,
      secondaryWeapon: localLoadout.secondaryWeapon,
      meleeWeapon: localLoadout.meleeWeapon,
      grenadeType: localLoadout.grenadeType,
      appearance: JSON.parse(JSON.stringify(localLoadout.appearance))
    });
    players.push(localSoldier);

    // 2. Populate remaining slots up to maxPlayers (6 players max per match)
    const botNames = [
      'Viper-X',
      'GhostRecon',
      'ShadowHawk',
      'BlazeTitan',
      'CyberWolf'
    ];
    const botOutfits = ['urban_navy', 'crimson_elite', 'desert_sand', 'cyber_neon', 'arctic_frost'];
    const botHelmets = ['helmet_m1', 'beret_red', 'helmet_desert', 'helmet_cyber', 'helmet_specops'];
    const botWeapons = [
      'ar_heavy', 'smg_dual_uzi', 'ar_scar', 'sg_auto', 'snp_dragunov',
      'hvy_minigun', 'ar_famas', 'spc_saw_launcher', 'sg_riot', 'snp_barrett',
      'hvy_grenade_launcher', 'smg_ump45', 'pistol_magnum', 'ar_tavor'
    ];

    const targetTotal = matchConfig.mode === 'PRACTICE' ? 4 : matchConfig.maxPlayers;

    // If Bluetooth or Online mode has connected remote peers, spawn them; fill remaining slots with tactical bots if offline/hybrid
    const remoteRoster = window.__strikeConnectedPeers || [];
    for (let i = 1; i < targetTotal; i++) {
      const sp = currentMap.spawns[i % currentMap.spawns.length];
      const teamNum = isTeamMode ? (i % 2 === 0 ? 1 : 2) : 0;
      const peer = remoteRoster[i - 1];
      const botWepId = window.StrikeArsenal.getRandomLootWeaponId
        ? window.StrikeArsenal.getRandomLootWeaponId(localLoadout.primaryWeapon)
        : botWeapons[(i - 1) % botWeapons.length];

      if (peer && (matchConfig.mode === 'BLUETOOTH' || matchConfig.mode === 'ONLINE' || matchConfig.mode === 'TOURNAMENT')) {
        players.push(
          createSoldier({
            id: peer.id || ('peer_' + i),
            name: peer.name || ('Player ' + (i + 1)),
            isLocal: false,
            isBot: false,
            team: teamNum,
            x: sp.x,
            y: sp.y,
            primaryWeapon: botWepId
          })
        );
      } else {
        const botApp = JSON.parse(JSON.stringify(localLoadout.appearance));
        // Every bot gets its own Mini Militia face: expression, beard, mustache, hair & colours
        (function randomizeBotLook() {
          const O = window.StrikeArsenal.CUSTOMIZATION_OPTIONS;
          const pick = function (k) { const a = O[k] || []; return a.length ? a[Math.floor(Math.random() * a.length)].id : undefined; };
          ['faceType', 'beardStyle', 'mustacheStyle', 'hairStyle', 'hairColor', 'skinTone', 'glassesStyle'].forEach(function (k) {
            const v = pick(k); if (v !== undefined) botApp[k] = v;
          });
          if (Math.random() < 0.55) botApp.glassesStyle = 'none';
        })();
        botApp.outfitColor = botOutfits[(i - 1) % botOutfits.length];
        botApp.helmetType = botHelmets[(i - 1) % botHelmets.length];
        botApp.backpackJet = i % 2 === 0 ? 'jet_military_orange' : 'jet_emerald';
        players.push(
          createSoldier({
            id: 'bot_' + i,
            name: botNames[(i - 1) % botNames.length],
            isLocal: false,
            isBot: true,
            rankLevel: (function () {
              const base = { NOOB: 2, EASY: 5, MEDIUM: 10, HARD: 15 }[matchConfig.botDifficulty] || 4;
              return Math.max(1, Math.min(22, base + Math.floor(Math.random() * 5) - 2));
            })(),
            botDifficulty: matchConfig.botDifficulty,
            team: teamNum,
            x: sp.x,
            y: sp.y,
            primaryWeapon: botWepId,
            secondaryWeapon: i % 2 === 0 ? 'pistol_desert' : 'pistol_magnum',
            grenadeType: i % 3 === 0 ? 'plasma' : (i % 3 === 1 ? 'gas' : 'frag'),
            appearance: botApp
          })
        );
      }
    }

    // Seed initial ground loot guns & grenade packs across the map for instant Mini Militia looting
    const midX = (currentMap.width || 3600) * 0.5;
    spawnDroppedWeapon(midX - 520, 1420, window.StrikeArsenal.getRandomLootWeaponId(), 0, -40, 'Map Loot');
    spawnDroppedWeapon(midX + 520, 1420, window.StrikeArsenal.getRandomLootWeaponId(), 0, -40, 'Map Loot');
    spawnDroppedGrenade(midX - 240, 1140, 'plasma', 2, 0, -30);
    spawnDroppedGrenade(midX + 240, 1140, 'gas', 2, 0, -30);

    window.StrikeNetVoice.setRoomCode(matchConfig.roomCode, localSoldier.team);

    document.getElementById('lobby-screen').style.display = 'none';
    document.getElementById('results-modal').style.display = 'none';
    document.getElementById('pause-modal').style.display = 'none';
    document.getElementById('combat-hud-layer').style.display = 'block';

    if (window.StrikeAudio) {
      window.StrikeAudio.play('match_start', 'sfx');
      if (window.StrikeAudio.startAmbient) window.StrikeAudio.startAmbient(currentMap.ambientType || currentMap.name);
    }
    isRunning = true;
    isPaused = false;
    updateHudDom();
  }

  // ---- MAIN FIXED-TIMESTEP 60HZ PHYSICS & RENDER LOOP ----
  function gameLoop(timestampMs) {
    if (!lastFrameMs) lastFrameMs = timestampMs;
    const rawDt = (timestampMs - lastFrameMs) / 1000;
    const frameDt = Number.isFinite(rawDt) ? Math.min(MAX_ACCUM_DT, Math.max(0, rawDt)) : FIXED_DT;
    lastFrameMs = timestampMs;
    elapsedSec += frameDt;
    if (isRunning && !isPaused && !document.hidden) adaptRenderScale(frameDt);

    if (isRunning && !isPaused) {
      physicsAccumulator = Math.min(MAX_ACCUM_DT, physicsAccumulator + frameDt);
      let subSteps = 0;
      while (physicsAccumulator >= FIXED_DT && subSteps < 4 && isRunning && !isPaused) {
        for (let i = 0; i < players.length; i++) { players[i]._px = players[i].x; players[i]._py = players[i].y; }
        updateMatch(FIXED_DT);
        physicsAccumulator -= FIXED_DT;
        subSteps++;
      }
      // Interpolate soldiers between the last two fixed physics steps => smooth on 90/120 Hz screens
      const alpha = Math.max(0, Math.min(1, physicsAccumulator / FIXED_DT));
      beginRenderInterpolation(alpha);
      updateCamera(frameDt);
      updateHudDom();
    }
    if (canvas && ctx && currentMap) {
      renderWorld();
    } else if (previewCtx) {
      renderCustomizationPreview();
    }
    endRenderInterpolation();

    requestAnimationFrame(gameLoop);
  }

  const _interpSaved = [];
  function beginRenderInterpolation(alpha) {
    _interpSaved.length = 0;
    for (let i = 0; i < players.length; i++) {
      const p = players[i];
      if (typeof p._px !== 'number') continue;
      const dx = p.x - p._px, dy = p.y - p._py;
      if (dx * dx + dy * dy > 80 * 80) continue; // teleport / respawn: don't smear
      _interpSaved.push(p, p.x, p.y);
      p.x = p._px + dx * alpha;
      p.y = p._py + dy * alpha;
    }
  }
  function endRenderInterpolation() {
    for (let i = 0; i < _interpSaved.length; i += 3) {
      _interpSaved[i].x = _interpSaved[i + 1];
      _interpSaved[i].y = _interpSaved[i + 2];
    }
    _interpSaved.length = 0;
  }

  function updateMatch(dt) {
    // Match Countdown
    timeRemainingSec -= dt;
    if (timeRemainingSec <= 0) {
      timeRemainingSec = 0;
      finishMatch('TIME_UP');
      return;
    }

    if (screenShake > 0) {
      screenShake = Math.max(0, screenShake - dt * 36);
    }

    const localP = getLocalPlayer();
    if (localP) {
      localP.isSpeaking = window.StrikeNetVoice.isLocalSpeaking();
      localP.scoped = !!(scopeZoomActive && localP.hp > 0);
      applyLocalInputToPlayer(localP, dt);
    }

    // Update all 6 soldiers
    for (let i = 0; i < players.length; i++) {
      const p = players[i];
      if (p.isBot && p.hp > 0) {
        updateBotAi(p, dt);
      }
      updateSoldierPhysicsAndTimers(p, dt);
      if (p.hp > 0) {
        const pw = window.StrikeArsenal.getWeapon(p.weaponId);
        if (pw && (pw.laserSight || p.scoped)) {
          p.laserLen = computeLaserLength(p, p.scoped ? 740 : 480);
        }
      }
    }

    // Soft player-vs-player horizontal separation + final boundary verification
    resolvePlayerSeparation(dt);

    updateBullets(dt);
    updateGrenades(dt);
    updateGasClouds(dt);
    updatePickups(dt);
    updateDroppedLoot(dt);
    updateSupplyDrops(dt);
    updateParticles(dt);

    // Broadcast state over Bluetooth or Firestore Online every 65ms
    netBroadcastTimer += dt;
    if (
      netBroadcastTimer >= 0.065 &&
      localP &&
      (matchConfig.mode === 'BLUETOOTH' || matchConfig.mode === 'ONLINE' || matchConfig.mode === 'TOURNAMENT')
    ) {
      netBroadcastTimer = 0;
      window.StrikeNetVoice.broadcastPlayerState(matchConfig.mode, {
        id: localP.id,
        name: localP.name,
        team: localP.team,
        x: Math.round(localP.x),
        y: Math.round(localP.y),
        vx: Math.round(localP.vx),
        vy: Math.round(localP.vy),
        aimAngle: Math.round(localP.aimAngle * 100) / 100,
        hp: localP.hp,
        shield: localP.shield,
        fuel: Math.round(localP.fuel),
        weaponId: localP.weaponId,
        animState: localP.animState,
        jetpacking: localP.jetpacking,
        kills: localP.kills,
        deaths: localP.deaths,
        score: localP.score
      });
    }
  }

  function applyLocalInputToPlayer(p, dt) {
    if (p.hp <= 0) {
      if (window.StrikeAudio && window.StrikeAudio.setLoop) window.StrikeAudio.setLoop('jetpack_thrust', false);
      return;
    }
    const wep = window.StrikeArsenal.getWeapon(p.weaponId);
    const crouchMult = p.crouching ? 0.56 : 1.0;
    const speedMult = (wep.weightSpeedMult || 1.0) * (p.speedBoostTimer > 0 ? 1.32 : 1.0) * crouchMult;

    // Frame-rate independent horizontal acceleration & damping (preserves explosion knockback & recoil)
    if (Math.abs(input.moveX) > 0.08) {
      const targetVx = input.moveX * MOVE_SPEED * speedMult;
      const accelRate = p.onGround ? 18 : 11;
      p.vx += (targetVx - p.vx) * Math.min(1, accelRate * dt);
    } else {
      const damp = p.onGround ? Math.pow(0.0005, dt) : Math.pow(0.14, dt);
      p.vx *= damp;
      if (Math.abs(p.vx) < 2) p.vx = 0;
    }

    // Crouch / Jump
    p.crouching = input.moveY > 0.55 && p.onGround;
    if ((input.jumpPressed || input.moveY < -0.62) && p.onGround) {
      p.vy = JUMP_VELOCITY;
      p.onGround = false;
      input.jumpPressed = false;
      window.StrikeAudio.play('jump', 'sfx');
    } else if (!p.onGround) {
      input.jumpPressed = false;
    }

    // Jetpack Thrust
    const wantJet = input.jetpack || (input.moveY < -0.75 && !p.onGround);
    if (p.fuel <= 1) p.jetLocked = true;            // burned out: must recover before relighting
    if (p.jetLocked && p.fuel >= 18) p.jetLocked = false;
    if (wantJet && !p.jetLocked) {
      if (!p.jetpacking) {
        p.jetSpool = 0;
        if (p.onGround) p.vy = Math.min(p.vy, -120); // crisp lift-off
      }
      p.jetpacking = true;
      p.jetSpool = Math.min(1, (p.jetSpool || 0) + dt * 8);   // ~0.12 s thrust spool-up
      p.vy += JETPACK_THRUST * (0.55 + 0.45 * p.jetSpool) * dt;
      if (p.vy < MAX_RISE_SPEED) p.vy = MAX_RISE_SPEED;
      p.fuel = Math.max(0, p.fuel - 30 * dt);
    } else {
      if (p.jetpacking && p.fuel <= 1) {
        floatingTexts.push({ x: p.x, y: p.y - 40, text: 'NO FUEL', color: '#F59E0B', life: 0.7 });
      }
      p.jetpacking = false;
    }
    if (window.StrikeAudio && window.StrikeAudio.setLoop) {
      window.StrikeAudio.setLoop('jetpack_thrust', p.jetpacking, 'sfx');
    }

    // 360° Aim & Shoot
    if (input.aimActive) {
      p.aimAngle = Math.atan2(input.aimY, input.aimX);
    }
    if (input.firing) {
      tryFireWeapon(p);
    }
  }

  function updateSoldierPhysicsAndTimers(p, dt) {
    // Respawn handling
    if (p.hp <= 0) {
      p.vx = 0;
      p.vy = 0;
      p.jetpacking = false;
      p.animState = 'DEATH';
      p.respawnTimerSec -= dt;
      if (p.respawnTimerSec <= 0) {
        respawnSoldier(p);
      }
      return;
    }

    if (p.invulnerableTimerSec > 0) p.invulnerableTimerSec = Math.max(0, p.invulnerableTimerSec - dt);
    if (p.speedBoostTimer > 0) p.speedBoostTimer = Math.max(0, p.speedBoostTimer - dt);
    if (p.damageBoostTimer > 0) p.damageBoostTimer = Math.max(0, p.damageBoostTimer - dt);
    if (p.muzzleFlashTimer > 0) p.muzzleFlashTimer = Math.max(0, p.muzzleFlashTimer - dt);
    if (p.recoilKick > 0) p.recoilKick = Math.max(0, p.recoilKick - dt * 1.4);
    if (p.hitFlashTimer > 0) p.hitFlashTimer = Math.max(0, p.hitFlashTimer - dt);

    // Reload timer
    if (p.reloadTimerMs > 0) {
      p.reloadTimerMs -= dt * 1000;
      if (p.reloadTimerMs <= 0) {
        completeReload(p);
      }
    }

    if (p.fireCooldownMs > 0) {
      p.fireCooldownMs = Math.max(0, p.fireCooldownMs - dt * 1000);
    }

    // Jetpack Fuel Regeneration when not thrusting
    if (!p.jetpacking) {
      const regenRate = p.onGround ? 38 : 16;
      p.fuel = Math.min(p.maxFuel, p.fuel + regenRate * dt);
    }

    // Gravity
    p.vy = Math.min(MAX_FALL_SPEED, p.vy + GRAVITY * dt);

    // Integrate Position & Resolve 100% Solid 4-Sided Map Platform & Environmental Boundary Collisions
    // Directional swept-axis resolution prevents corner snagging and thin-platform wrong-side snapping.
    const platforms = interiorPlatforms;
    const subSteps = 2;
    const stepDt = dt / subSteps;
    const SKIN = 0.5;
    p.onGround = false;

    for (let s = 0; s < subSteps; s++) {
      // 1. Move along X axis and resolve horizontal solid wall/platform collisions
      const prevX = p.x;
      p.x += p.vx * stepDt;
      for (let i = 0; i < platforms.length; i++) {
        const box = platforms[i];
        if (
          p.x + PLAYER_HALF_W > box.x &&
          p.x - PLAYER_HALF_W < box.x + box.w &&
          p.y + PLAYER_HALF_H > box.y + SKIN &&
          p.y - PLAYER_HALF_H < box.y + box.h - SKIN
        ) {
          if (prevX + PLAYER_HALF_W <= box.x + SKIN) {
            p.x = box.x - PLAYER_HALF_W;
          } else if (prevX - PLAYER_HALF_W >= box.x + box.w - SKIN) {
            p.x = box.x + box.w + PLAYER_HALF_W;
          } else {
            const overlapLeft = (p.x + PLAYER_HALF_W) - box.x;
            const overlapRight = (box.x + box.w) - (p.x - PLAYER_HALF_W);
            p.x = overlapLeft < overlapRight ? (box.x - PLAYER_HALF_W) : (box.x + box.w + PLAYER_HALF_W);
          }
          p.vx = 0;
        }
      }

      // 2. Move along Y axis and resolve vertical floor & ceiling solid collisions
      const prevY = p.y;
      p.y += p.vy * stepDt;
      for (let i = 0; i < platforms.length; i++) {
        const box = platforms[i];
        if (
          p.x + PLAYER_HALF_W > box.x + SKIN &&
          p.x - PLAYER_HALF_W < box.x + box.w - SKIN &&
          p.y + PLAYER_HALF_H > box.y &&
          p.y - PLAYER_HALF_H < box.y + box.h
        ) {
          if (prevY + PLAYER_HALF_H <= box.y + SKIN) {
            p.y = box.y - PLAYER_HALF_H;
            if (p.vy > 0) p.vy = 0;
            p.onGround = true;
          } else if (prevY - PLAYER_HALF_H >= box.y + box.h - SKIN) {
            p.y = box.y + box.h + PLAYER_HALF_H;
            if (p.vy < 0) p.vy = 0;
          } else {
            const overlapTop = (p.y + PLAYER_HALF_H) - box.y;
            const overlapBottom = (box.y + box.h) - (p.y - PLAYER_HALF_H);
            if (overlapTop <= overlapBottom) {
              p.y = box.y - PLAYER_HALF_H;
              if (p.vy > 0) p.vy = 0;
              p.onGround = true;
            } else {
              p.y = box.y + box.h + PLAYER_HALF_H;
              if (p.vy < 0) p.vy = 0;
            }
          }
        }
      }
    }

    // Clamp inside exact precomputed environmental perimeter boundaries with velocity zeroing & NaN guard
    if (!Number.isFinite(p.x) || !Number.isFinite(p.y)) {
      respawnSoldier(p);
      return;
    }
    if (!Number.isFinite(p.vx)) p.vx = 0;
    if (!Number.isFinite(p.vy)) p.vy = 0;
    p.vx = Math.max(-720, Math.min(720, p.vx));
    p.vy = Math.max(-680, Math.min(MAX_FALL_SPEED, p.vy));

    clampSoldierToMapBounds(p);
    updateSoldierFeedback(p, dt);

    // Determine current Animation State out of the 23 states
    if (p.reloadTimerMs > 0) {
      p.animState = 'RELOAD';
    } else if (p.hitFlashTimer > 0.05) {
      p.animState = 'DAMAGE_HIT';
    } else if (p.muzzleFlashTimer > 0) {
      p.animState = 'SHOOT';
    } else if (p.jetpacking) {
      p.animState = p.vy < -60 ? 'JETPACK_FLY_UP' : 'JETPACK_HOVER';
    } else if (!p.onGround) {
      p.animState = p.vy < 0 ? 'JUMP' : 'FALL';
    } else if (p.crouching) {
      p.animState = 'CROUCH';
    } else if (Math.abs(p.vx) > 125) {
      p.animState = 'RUN';
    } else if (Math.abs(p.vx) > 18) {
      p.animState = 'WALK';
    } else if (p.invulnerableTimerSec > 0.8) {
      p.animState = 'RESPAWN';
    } else {
      p.animState = 'IDLE';
    }
  }

  // Footsteps synced to stride, landing thuds & dust, jetpack flame/smoke for every soldier
  function updateSoldierFeedback(p, dt) {
    const localP = getLocalPlayer();
    const dist = localP ? Math.hypot(p.x - localP.x, p.y - localP.y) : 0;
    const audible = dist < 900;
    if (p.onGround && !p.crouching && Math.abs(p.vx) > 30) {
      p._stepAcc = (p._stepAcc || 0) + Math.abs(p.vx) * dt;
      if (p._stepAcc > 52) {
        p._stepAcc = 0;
        if (audible) window.StrikeAudio.play('footstep', 'sfx', dist, p.x);
      }
    } else {
      p._stepAcc = 0;
    }
    if (!p.onGround) {
      p._airVy = p.vy;
    } else if (p._wasGround === false && (p._airVy || 0) > 230) {
      const hard = Math.min(1, (p._airVy - 230) / 260);
      if (audible) window.StrikeAudio.play('land_thud', 'sfx', dist, p.x);
      for (let i = 0; i < 4 + Math.round(hard * 6); i++) {
        spawnParticle(p.x + (Math.random() - 0.5) * 22, p.y + PLAYER_HALF_H - 2, (Math.random() - 0.5) * 130, -30 - Math.random() * 50, 'rgba(203,213,225,0.9)', 0.35);
      }
    }
    p._wasGround = p.onGround;
    if (p.jetpacking) {
      p._jetFx = (p._jetFx || 0) + dt;
      if (p._jetFx > 0.035) {
        p._jetFx = 0;
        const back = Math.cos(p.aimAngle) < 0 ? 12 : -12;
        spawnParticle(p.x + back, p.y + 10, (Math.random() - 0.5) * 50, 170 + Math.random() * 60, Math.random() < 0.5 ? '#FDBA74' : '#38BDF8', 0.22);
        if (Math.random() < 0.45) spawnParticle(p.x + back, p.y + 18, (Math.random() - 0.5) * 30, 60, 'rgba(148,163,184,0.75)', 0.5);
      }
    }
  }

  function clampSoldierToMapBounds(p) {
    if (!currentMap) return;
    const minX = mapBounds.left + PLAYER_HALF_W;
    const maxX = mapBounds.right - PLAYER_HALF_W;
    const minY = mapBounds.top + PLAYER_HALF_H;
    const maxY = mapBounds.bottom - PLAYER_HALF_H;
    if (p.x < minX) { p.x = minX; if (p.vx < 0) p.vx = 0; }
    if (p.x > maxX) { p.x = maxX; if (p.vx > 0) p.vx = 0; }
    if (p.y < minY) { p.y = minY; if (p.vy < 0) p.vy = 0; }
    if (p.y >= maxY) { p.y = maxY; if (p.vy > 0) p.vy = 0; p.onGround = true; }
  }

  function resolvePlayerSeparation(dt) {
    const minDistX = PLAYER_HALF_W * 1.85;
    const minDistY = PLAYER_HALF_H * 1.75;
    for (let i = 0; i < players.length; i++) {
      const a = players[i];
      if (a.hp <= 0) continue;
      for (let j = i + 1; j < players.length; j++) {
        const b = players[j];
        if (b.hp <= 0) continue;
        const dx = b.x - a.x;
        const dy = b.y - a.y;
        if (Math.abs(dx) < minDistX && Math.abs(dy) < minDistY) {
          const dir = dx >= 0 ? 1 : -1;
          const push = (minDistX - Math.abs(dx)) * Math.min(1, 10 * dt) * 0.5;
          a.vx -= dir * push * 18;
          b.vx += dir * push * 18;
        }
      }
    }
  }

  // Continuous line-segment vs AABB intersection helper with exact hit surface normal (nx, ny)
  function segmentIntersectsBox(x0, y0, x1, y1, rx, ry, rw, rh) {
    let t0 = 0.0;
    let t1 = 1.0;
    let nx = 0;
    let ny = 0;
    const dx = x1 - x0;
    const dy = y1 - y0;
    const p = [-dx, dx, -dy, dy];
    const q = [x0 - rx, rx + rw - x0, y0 - ry, ry + rh - y0];
    const normals = [
      [-1, 0], // left face
      [1, 0],  // right face
      [0, -1], // top face
      [0, 1]   // bottom face
    ];

    for (let i = 0; i < 4; i++) {
      if (p[i] === 0) {
        if (q[i] < 0) return null;
      } else {
        const t = q[i] / p[i];
        if (p[i] < 0) {
          if (t > t1) return null;
          if (t > t0) {
            t0 = t;
            nx = normals[i][0];
            ny = normals[i][1];
          }
        } else {
          if (t < t0) return null;
          if (t < t1) t1 = t;
        }
      }
    }
    if (t0 > t1) return null;
    // If segment started already inside box, infer nearest exit normal
    if (nx === 0 && ny === 0) {
      const dl = Math.abs(x0 - rx);
      const dr = Math.abs(rx + rw - x0);
      const dtTop = Math.abs(y0 - ry);
      const db = Math.abs(ry + rh - y0);
      const m = Math.min(dl, dr, dtTop, db);
      if (m === dtTop) ny = -1;
      else if (m === db) ny = 1;
      else if (m === dl) nx = -1;
      else nx = 1;
    }
    return {
      t: t0,
      x: x0 + t0 * dx,
      y: y0 + t0 * dy,
      nx: nx,
      ny: ny
    };
  }

  function hasLineOfSight(x0, y0, x1, y1) {
    const platforms = (currentMap && currentMap.platforms) || [];
    for (let i = 0; i < platforms.length; i++) {
      const pl = platforms[i];
      if (segmentIntersectsBox(x0, y0, x1, y1, pl.x, pl.y, pl.w, pl.h) !== null) {
        return false;
      }
    }
    return true;
  }

  function computeLaserLength(p, maxDist) {
    const startX = p.x + Math.cos(p.aimAngle) * 24;
    const startY = p.y - 6 + Math.sin(p.aimAngle) * 24;
    const endX = startX + Math.cos(p.aimAngle) * maxDist;
    const endY = startY + Math.sin(p.aimAngle) * maxDist;
    let bestT = 1.0;

    const platforms = (currentMap && currentMap.platforms) || [];
    for (let i = 0; i < platforms.length; i++) {
      const pl = platforms[i];
      const hit = segmentIntersectsBox(startX, startY, endX, endY, pl.x, pl.y, pl.w, pl.h);
      if (hit && hit.t < bestT) bestT = hit.t;
    }
    for (let i = 0; i < players.length; i++) {
      const t = players[i];
      if (t.hp <= 0 || t.id === p.id) continue;
      if (p.team !== 0 && p.team === t.team) continue;
      const hit = segmentIntersectsBox(
        startX, startY, endX, endY,
        t.x - PLAYER_HALF_W, t.y - PLAYER_HALF_H, PLAYER_HALF_W * 2, PLAYER_HALF_H * 2
      );
      if (hit && hit.t < bestT) bestT = hit.t;
    }
    return Math.max(24, bestT * maxDist + 24);
  }

  // ---- WEAPON FIRING, RELOAD & GRENADES ----
  function tryFireWeapon(p) {
    if (p.hp <= 0 || p.reloadTimerMs > 0 || p.fireCooldownMs > 0) return;
    const wep = window.StrikeArsenal.getWeapon(p.weaponId);
    const slot = p.activeSlotIndex;

    if (!wep.isMelee && p.magAmmo[slot] <= 0) {
      window.StrikeAudio.play('empty_click', 'weapon');
      startReload(p);
      return;
    }

    p.fireCooldownMs = wep.fireRateMs;
    p.muzzleFlashTimer = 0.07;
    p.recoilKick = (wep.recoil || 2) * 0.025;

    if (!wep.isMelee) {
      p.magAmmo[slot] = Math.max(0, p.magAmmo[slot] - 1);
    }

    const localP = getLocalPlayer();
    const dist = localP ? Math.hypot(p.x - localP.x, p.y - localP.y) : 0;
    window.StrikeAudio.play(wep.sfx || 'rifle_fire', 'weapon', dist, p.x);

    // Recoil pushback on heavy weapons
    p.vx -= Math.cos(p.aimAngle) * (wep.recoil || 1) * 8;

    const pellets = wep.pellets || 1;
    const dmgMult = p.damageBoostTimer > 0 ? 1.65 : 1.0;
    const scopeSpec = window.StrikeArsenal.getWeaponScope ? window.StrikeArsenal.getWeaponScope(wep) : null;
    let stanceMult = 1.0;
    if (p.crouching) stanceMult *= 0.6;
    else if (!p.onGround) stanceMult *= p.jetpacking ? 1.45 : 1.3;
    else if (Math.abs(p.vx) > 60) stanceMult *= 1.25;
    const effectiveSpread = (wep.spreadDeg || 2) * stanceMult * (p.scoped && scopeSpec ? (scopeSpec.spreadMult || 0.5) : 1.0);
    if (!wep.isMelee && !wep.isFlame && dist < 900) {
      // ejected shell casing
      const side = Math.cos(p.aimAngle) >= 0 ? -1 : 1;
      spawnParticle(p.x, p.y - 8, side * (60 + Math.random() * 60), -140 - Math.random() * 60, '#FBBF24', 0.55, true);
    }

    const platforms = (currentMap && currentMap.platforms) || [];
    const shoulderX = p.x;
    const shoulderY = p.y - 6;

    for (let i = 0; i < pellets; i++) {
      const spreadRad = ((Math.random() - 0.5) * effectiveSpread * Math.PI) / 180;
      const angle = p.aimAngle + spreadRad;
      let muzzleX = shoulderX + Math.cos(p.aimAngle) * 22;
      let muzzleY = shoulderY + Math.sin(p.aimAngle) * 22;

      // Prevent spawning bullets past thin walls at point-blank range
      for (let wIdx = 0; wIdx < platforms.length; wIdx++) {
        const pl = platforms[wIdx];
        if (segmentIntersectsBox(shoulderX, shoulderY, muzzleX, muzzleY, pl.x, pl.y, pl.w, pl.h) !== null) {
          muzzleX = shoulderX;
          muzzleY = shoulderY;
          break;
        }
      }

      bullets.push({
        ownerId: p.id,
        ownerName: p.name,
        ownerTeam: p.team,
        weaponName: wep.name,
        x: muzzleX,
        y: muzzleY,
        vx: Math.cos(angle) * wep.bulletSpeed,
        vy: Math.sin(angle) * wep.bulletSpeed,
        damage: Math.round(wep.damage * dmgMult),
        rangeLeft: wep.range,
        color: wep.tracerColor || '#FDE047',
        explosiveRadius: wep.explosiveRadius || 0,
        isFlame: !!wep.isFlame,
        isMelee: !!wep.isMelee,
        isSawBlade: !!wep.isSawBlade,
        bouncesLeft: wep.bouncesLeft || 0,
        isGrenadeLauncher: !!wep.isGrenadeLauncher,
        pierce: !!wep.pierce,
        hitIds: [],
        rot: 0
      });
    }

    if (!wep.isMelee && p.magAmmo[slot] <= 0 && p.reserveAmmo[slot] > 0) {
      startReload(p);
    }
  }

  function startReload(p) {
    if (!p || p.hp <= 0 || p.reloadTimerMs > 0) return;
    const slot = p.activeSlotIndex;
    const wep = window.StrikeArsenal.getWeapon(p.weaponId);
    if (wep.isMelee || p.magAmmo[slot] >= wep.magSize || p.reserveAmmo[slot] <= 0) return;
    p.reloadTimerMs = wep.reloadMs;
    p.animState = 'RELOAD';
    if (p.isLocal) {
      window.StrikeAudio.play('reload_clip', 'weapon');
    }
  }

  function completeReload(p) {
    const slot = p.activeSlotIndex;
    const wep = window.StrikeArsenal.getWeapon(p.weaponId);
    const needed = wep.magSize - p.magAmmo[slot];
    const taken = Math.min(needed, p.reserveAmmo[slot]);
    p.magAmmo[slot] += taken;
    p.reserveAmmo[slot] -= taken;
    p.reloadTimerMs = 0;
  }

  function swapWeaponSlot(p) {
    if (!p || p.hp <= 0) return;
    p.reloadTimerMs = 0;
    p.activeSlotIndex = (p.activeSlotIndex + 1) % p.weaponSlots.length;
    p.weaponId = p.weaponSlots[p.activeSlotIndex];
    p.animState = 'WEAPON_SWITCH';
    if (p.isLocal) {
      window.StrikeAudio.play('weapon_switch', 'sfx');
      updateHudDom();
    }
  }

  function triggerMeleeAttack(p) {
    if (!p || p.hp <= 0) return;
    const prevSlot = p.activeSlotIndex;
    p.activeSlotIndex = 2;
    p.weaponId = p.weaponSlots[2];
    p.fireCooldownMs = 0;
    tryFireWeapon(p);
    p.activeSlotIndex = prevSlot;
    p.weaponId = p.weaponSlots[prevSlot];
  }

  function applyGrenadeForce(g, forceX, forceY) {
    g.fx += forceX;
    g.fy += forceY;
  }

  function throwGrenade(p) {
    if (!p || p.hp <= 0 || p.grenadeCount <= 0) return;
    const gSpec = window.StrikeArsenal.GRENADES[p.grenadeType] || window.StrikeArsenal.GRENADES.frag;
    p.grenadeCount -= 1;
    p.animState = 'GRENADE_THROW';
    window.StrikeAudio.play('grenade_throw', 'weapon');

    // Force-based parabolic launch along aim direction (no sky-launch bug)
    let throwAngle = Number.isFinite(p.aimAngle) ? p.aimAngle : 0;
    // Guard against accidental straight-up aim when player lifts thumb off aim stick to tap the Grenade button above it
    if (p.isLocal && !input.aimActive && Math.sin(throwAngle) < -0.72) {
      const facingRight = Math.abs(input.moveX) > 0.15 ? (input.moveX >= 0) : (Math.cos(throwAngle) >= 0);
      throwAngle = facingRight ? -0.22 : (Math.PI + 0.22);
      p.aimAngle = throwAngle;
    }

    const dirX = Math.cos(throwAngle);
    const dirY = Math.sin(throwAngle);
    const horizFactor = Math.abs(dirX);
    // Gentle Mini Militia lob arc ONLY for near-horizontal throws (never stacks extra lift onto upward aims)
    const naturalLobLift = (dirY > -0.42 && dirY < 0.42) ? (-135 * horizFactor) : 0;

    let spawnX = p.x + dirX * 18;
    let spawnY = p.y - 8 + dirY * 18;
    const platforms = (currentMap && currentMap.platforms) || [];
    for (let i = 0; i < platforms.length; i++) {
      const pl = platforms[i];
      if (segmentIntersectsBox(p.x, p.y - 8, spawnX, spawnY, pl.x - 6, pl.y - 6, pl.w + 12, pl.h + 12) !== null) {
        spawnX = p.x;
        spawnY = p.y - 8;
        break;
      }
    }

    const mass = gSpec.id === 'plasma' ? 0.36 : 0.42;
    const impulseX = mass * (dirX * gSpec.throwSpeed + p.vx * 0.22);
    const impulseY = mass * Math.max(-440, dirY * gSpec.throwSpeed + naturalLobLift + Math.min(0, p.vy * 0.12));

    grenades.push({
      ownerId: p.id,
      ownerName: p.name,
      ownerTeam: p.team,
      type: gSpec.id,
      name: gSpec.name || 'Grenade',
      x: spawnX,
      y: spawnY,
      vx: impulseX / mass,
      vy: impulseY / mass,
      fx: 0,
      fy: 0,
      mass: mass,
      dragCoeff: 0.055,
      grounded: false,
      rot: 0,
      ageSec: 0,
      lastBounceMs: 0,
      fuseMs: gSpec.fuseMs,
      maxFuseMs: gSpec.fuseMs,
      damage: gSpec.damage,
      radius: gSpec.radius,
      bounciness: gSpec.bounciness,
      color: gSpec.color,
      glowColor: gSpec.glowColor
    });
  }

  // ---- PROJECTILE & EXPLOSION UPDATES (Continuous Sweep vs Solid Walls) ----
  function updateBullets(dt) {
    const platforms = (currentMap && currentMap.platforms) || [];
    for (let i = bullets.length - 1; i >= 0; i--) {
      const b = bullets[i];
      if (b.isGrenadeLauncher) {
        b.vy += GRENADE_GRAVITY * 0.68 * dt;
      }
      if (b.isSawBlade) {
        b.rot = (b.rot || 0) + dt * 26;
      }
      const prevX = b.x;
      const prevY = b.y;
      const stepX = b.vx * dt;
      const stepY = b.vy * dt;
      const nextX = prevX + stepX;
      const nextY = prevY + stepY;
      b.rangeLeft -= Math.hypot(stepX, stepY);

      if (b.isFlame && Math.random() < 0.5) {
        spawnParticle(prevX, prevY, (Math.random() - 0.5) * 60, -40, '#F97316', 0.22, false);
      } else if (b.explosiveRadius > 55 && Math.random() < 0.55) {
        spawnParticle(prevX, prevY, (Math.random() - 0.5) * 30, (Math.random() - 0.5) * 30, '#E2E8F0', 0.28, false);
      }

      // 1. Continuous line-segment sweep against ALL map walls/platforms so bullets NEVER pass through walls
      let wallHit = null;
      for (let j = 0; j < platforms.length; j++) {
        const plat = platforms[j];
        const hit = segmentIntersectsBox(prevX, prevY, nextX, nextY, plat.x, plat.y, plat.w, plat.h);
        if (hit && (!wallHit || hit.t < wallHit.t)) {
          wallHit = hit;
        }
      }

      // 2. Continuous segment check against enemy soldiers (only before any wall hit!)
      let playerHit = null;
      let hitTarget = null;
      for (let j = 0; j < players.length; j++) {
        const target = players[j];
        if (target.hp <= 0 || target.id === b.ownerId) continue;
        if (b.ownerTeam !== 0 && b.ownerTeam === target.team) continue;
        if (b.hitIds && b.hitIds.indexOf(target.id) !== -1) continue;

        const rx = target.x - (PLAYER_HALF_W + 5);
        const ry = target.y - (PLAYER_HALF_H + 5);
        const rw = (PLAYER_HALF_W + 5) * 2;
        const rh = (PLAYER_HALF_H + 5) * 2;
        const hit = segmentIntersectsBox(prevX, prevY, nextX, nextY, rx, ry, rw, rh);
        if (hit && (!wallHit || hit.t < wallHit.t) && (!playerHit || hit.t < playerHit.t)) {
          playerHit = hit;
          hitTarget = target;
        }
      }

      if (playerHit && hitTarget) {
        if (b.explosiveRadius > 0) {
          triggerExplosion(playerHit.x, playerHit.y, b.damage, b.explosiveRadius, b.ownerId, b.ownerName, b.ownerTeam, b.weaponName, hitTarget.id);
          bullets.splice(i, 1);
          continue;
        } else {
          applyDamageToSoldier(hitTarget, b.damage, b.ownerId, b.ownerName, b.weaponName, Math.atan2(b.vy, b.vx), false);
          const lpH = getLocalPlayer();
          if (lpH && b.ownerId === lpH.id) window.StrikeAudio.play('hit_marker', 'sfx');
          else if (lpH && hitTarget.id === lpH.id) window.StrikeAudio.play('player_hurt', 'sfx');
          if (b.pierce && (!b.hitIds || b.hitIds.length < 1)) {
            b.hitIds.push(hitTarget.id);
            b.damage = Math.round(b.damage * 0.72);
          } else {
            bullets.splice(i, 1);
            continue;
          }
        }
      }

      // bullet whiz when an enemy round passes close to the local soldier
      if (!b.whizzed && !b.isFlame) {
        const lp = getLocalPlayer();
        if (lp && lp.hp > 0 && lp.id !== b.ownerId) {
          const d = Math.hypot(nextX - lp.x, nextY - lp.y);
          if (d < 46) { b.whizzed = true; window.StrikeAudio.play('bullet_whiz', 'weapon', d * 2, nextX); }
        }
      }

      if (wallHit) {
        if (!b.explosiveRadius && !b.isFlame && Math.random() < 0.6) {
          const lp = getLocalPlayer();
          const d = lp ? Math.hypot(wallHit.x - lp.x, wallHit.y - lp.y) : 0;
          if (d < 700) window.StrikeAudio.play('bullet_impact', 'weapon', d, wallHit.x);
        }
        if (b.isSawBlade && b.bouncesLeft > 0) {
          b.bouncesLeft -= 1;
          b.x = wallHit.x + wallHit.nx * 2.5;
          b.y = wallHit.y + wallHit.ny * 2.5;
          if (wallHit.nx !== 0) b.vx = -b.vx * 0.94;
          if (wallHit.ny !== 0) b.vy = -b.vy * 0.94;
          for (let k = 0; k < 6; k++) {
            spawnParticle(wallHit.x, wallHit.y, (Math.random() - 0.5) * 180, (Math.random() - 0.5) * 180, '#FDE047', 0.24, false);
          }
          continue;
        }
        if (b.explosiveRadius > 0) {
          triggerExplosion(wallHit.x, wallHit.y, b.damage, b.explosiveRadius, b.ownerId, b.ownerName, b.ownerTeam, b.weaponName, null);
        } else {
          for (let k = 0; k < 5; k++) {
            spawnParticle(wallHit.x, wallHit.y, (Math.random() - 0.5) * 140, (Math.random() - 0.5) * 140, b.color, 0.25, false);
          }
        }
        bullets.splice(i, 1);
        continue;
      }

      b.x = nextX;
      b.y = nextY;

      if (
        b.rangeLeft <= 0 ||
        b.x < mapBounds.left ||
        b.x > mapBounds.right ||
        b.y < mapBounds.top ||
        b.y > mapBounds.bottom
      ) {
        bullets.splice(i, 1);
      }
    }
  }

  function updateGrenades(dt) {
    const platforms = interiorPlatforms;
    const GRENADE_RADIUS = 6;
    const SUB_STEPS = 2;
    const stepDt = dt / SUB_STEPS;
    const nowMs = performance.now();

    for (let i = grenades.length - 1; i >= 0; i--) {
      const g = grenades[i];
      g.ageSec = (g.ageSec || 0) + dt;
      g.fuseMs -= dt * 1000;
      let exploded = false;

      for (let step = 0; step < SUB_STEPS; step++) {
        const prevX = g.x;
        const prevY = g.y;
        const m = g.mass || 0.42;

        // Force-based Newtonian dynamics: F_net = F_gravity + F_drag + F_rollingFriction
        g.fx = 0;
        g.fy = 0;
        applyGrenadeForce(g, 0, m * GRENADE_GRAVITY);
        applyGrenadeForce(g, -(g.dragCoeff || 0.055) * g.vx, -(g.dragCoeff || 0.055) * g.vy);
        if (g.grounded && Math.abs(g.vx) > 2) {
          applyGrenadeForce(g, -Math.sign(g.vx) * m * 460, 0);
        }

        // Symplectic Euler integration (a = F / m -> v += a * dt -> x += v * dt)
        const ax = g.fx / m;
        const ay = g.fy / m;
        g.vx += ax * stepDt;
        g.vy = Math.min(MAX_FALL_SPEED + 220, g.vy + ay * stepDt);
        if (g.grounded && Math.abs(g.vx) < 6) g.vx = 0;

        const nextX = prevX + g.vx * stepDt;
        const nextY = prevY + g.vy * stepDt;
        g.rot = (g.rot || 0) + g.vx * stepDt * 0.025;
        g.grounded = false;

        // 1. Find earliest solid interior platform collision along segment (exact surface normal)
        let wallHit = null;
        for (let j = 0; j < platforms.length; j++) {
          const plat = platforms[j];
          const hit = segmentIntersectsBox(
            prevX,
            prevY,
            nextX,
            nextY,
            plat.x - GRENADE_RADIUS,
            plat.y - GRENADE_RADIUS,
            plat.w + GRENADE_RADIUS * 2,
            plat.h + GRENADE_RADIUS * 2
          );
          if (hit && (!wallHit || hit.t < wallHit.t)) {
            wallHit = hit;
          }
        }

        // 2. Continuous direct body hit detection against enemy soldiers -> IMMEDIATE EXPLOSION & DEATH CRY!
        let bodyHit = null;
        let hitEnemy = null;
        for (let j = 0; j < players.length; j++) {
          const target = players[j];
          if (target.hp <= 0 || target.invulnerableTimerSec > 0) continue;
          if (target.id === g.ownerId) continue;
          if (g.ownerTeam !== 0 && g.ownerTeam === target.team) continue;

          const bodyHalfW = PLAYER_HALF_W + 9;
          const bodyHalfH = PLAYER_HALF_H + 9;
          const hit = segmentIntersectsBox(
            prevX,
            prevY,
            nextX,
            nextY,
            target.x - bodyHalfW,
            target.y - bodyHalfH,
            bodyHalfW * 2,
            bodyHalfH * 2
          );
          if (hit && (!wallHit || hit.t <= wallHit.t) && (!bodyHit || hit.t < bodyHit.t)) {
            bodyHit = hit;
            hitEnemy = target;
          }
        }

        if (bodyHit && hitEnemy) {
          triggerExplosion(
            bodyHit.x,
            bodyHit.y,
            Math.max(g.damage, 145),
            g.radius,
            g.ownerId,
            g.ownerName,
            g.ownerTeam,
            g.name || 'Grenade',
            hitEnemy.id
          );
          exploded = true;
          break;
        }

        // 3. Normal-based impulse restitution & surface friction on walls/floors/ceilings
        if (wallHit) {
          g.x = wallHit.x + wallHit.nx * 0.8;
          g.y = wallHit.y + wallHit.ny * 0.8;
          const vn = g.vx * wallHit.nx + g.vy * wallHit.ny;
          const impactSpeed = Math.abs(vn);

          if (vn < 0) {
            const impulseMag = -(1 + g.bounciness) * vn;
            g.vx += impulseMag * wallHit.nx;
            g.vy += impulseMag * wallHit.ny;
          }
          if (wallHit.nx !== 0) g.vy *= 0.86;
          if (wallHit.ny !== 0) {
            g.vx *= 0.82;
            if (wallHit.ny < 0 && Math.abs(g.vy) < 44) {
              g.vy = 0;
              g.grounded = true;
            }
          }

          if (impactSpeed > 65 && nowMs - (g.lastBounceMs || 0) > 85) {
            g.lastBounceMs = nowMs;
            const localP = getLocalPlayer();
            const dist = localP ? Math.hypot(g.x - localP.x, g.y - localP.y) : 0;
            window.StrikeAudio.play('grenade_bounce', 'sfx', dist);
          }
        } else {
          g.x = nextX;
          g.y = nextY;
        }

        // 4. Exact precomputed map environmental boundary collision resolution
        if (currentMap) {
          const minX = mapBounds.left + GRENADE_RADIUS;
          const maxX = mapBounds.right - GRENADE_RADIUS;
          const minY = mapBounds.top + GRENADE_RADIUS;
          const maxY = mapBounds.bottom - GRENADE_RADIUS;
          if (g.x < minX) { g.x = minX; g.vx = Math.abs(g.vx) * g.bounciness; }
          if (g.x > maxX) { g.x = maxX; g.vx = -Math.abs(g.vx) * g.bounciness; }
          if (g.y < minY) { g.y = minY; g.vy = Math.abs(g.vy) * g.bounciness; }
          if (g.y >= maxY) {
            g.y = maxY;
            if (Math.abs(g.vy) > 44) {
              g.vy = -Math.abs(g.vy) * g.bounciness;
            } else {
              g.vy = 0;
              g.grounded = true;
            }
            g.vx *= 0.82;
          }
        }
      }

      if (exploded) {
        if (g.type === 'gas') {
          spawnGasCloud(g.x, g.y, g.radius, g.ownerId, g.ownerName, g.ownerTeam);
        }
        grenades.splice(i, 1);
        continue;
      }

      // Proximity Mine arming & enemy sensor detonation
      if (g.type === 'proxy' && g.grounded && g.ageSec > 0.65) {
        g.vx = 0;
        for (let j = 0; j < players.length; j++) {
          const target = players[j];
          if (target.hp <= 0 || target.id === g.ownerId) continue;
          if (g.ownerTeam !== 0 && g.ownerTeam === target.team) continue;
          if (Math.hypot(target.x - g.x, target.y - g.y) <= 84) {
            triggerExplosion(g.x, g.y, g.damage, g.radius, g.ownerId, g.ownerName, g.ownerTeam, g.name || 'Proximity Mine', target.id);
            exploded = true;
            break;
          }
        }
        if (exploded) {
          grenades.splice(i, 1);
          continue;
        }
      }

      // Subtle flight smoke trail while moving fast
      if (Math.hypot(g.vx, g.vy) > 95 && Math.random() < 0.42) {
        spawnParticle(g.x, g.y, (Math.random() - 0.5) * 18, -14, g.glowColor || '#F97316', 0.22, false);
      }

      if (g.fuseMs <= 0) {
        if (g.type === 'gas') {
          spawnGasCloud(g.x, g.y, g.radius, g.ownerId, g.ownerName, g.ownerTeam);
          const localP = getLocalPlayer();
          const dist = localP ? Math.hypot(g.x - localP.x, g.y - localP.y) : 200;
          window.StrikeAudio.play('grenade_bounce', 'sfx', dist);
        } else {
          triggerExplosion(g.x, g.y, g.damage, g.radius, g.ownerId, g.ownerName, g.ownerTeam, g.name || 'Grenade', null);
        }
        grenades.splice(i, 1);
      }
    }
  }

  function spawnGasCloud(x, y, radius, ownerId, ownerName, ownerTeam) {
    gasClouds.push({
      x: x,
      y: y,
      radius: Math.max(120, radius || 155),
      ownerId: ownerId,
      ownerName: ownerName,
      ownerTeam: ownerTeam,
      life: 5.8,
      maxLife: 5.8,
      tickTimer: 0.15
    });
    for (let k = 0; k < 18; k++) {
      const ang = Math.random() * Math.PI * 2;
      const spd = 30 + Math.random() * 110;
      spawnParticle(x, y, Math.cos(ang) * spd, Math.sin(ang) * spd - 20, '#A3E635', 0.65, false);
    }
  }

  function updateGasClouds(dt) {
    for (let i = gasClouds.length - 1; i >= 0; i--) {
      const c = gasClouds[i];
      c.life -= dt;
      c.tickTimer -= dt;
      if (Math.random() < 0.35) {
        const ang = Math.random() * Math.PI * 2;
        const r = Math.random() * c.radius * 0.75;
        spawnParticle(c.x + Math.cos(ang) * r, c.y + Math.sin(ang) * r, (Math.random() - 0.5) * 24, -26, '#84CC16', 0.45, false);
      }
      if (c.tickTimer <= 0) {
        c.tickTimer = 0.42;
        for (let j = 0; j < players.length; j++) {
          const target = players[j];
          if (target.hp <= 0 || target.invulnerableTimerSec > 0) continue;
          if (c.ownerTeam !== 0 && c.ownerTeam === target.team && target.id !== c.ownerId) continue;
          if (Math.hypot(target.x - c.x, target.y - c.y) <= c.radius * 0.88) {
            applyDamageToSoldier(target, 14, c.ownerId, c.ownerName, 'Toxic Gas', 0, false);
          }
        }
      }
      if (c.life <= 0) gasClouds.splice(i, 1);
    }
  }

  function triggerExplosion(x, y, maxDamage, radius, attackerId, attackerName, attackerTeam, weaponLabel, directHitTargetId) {
    const localP = getLocalPlayer();
    const distToLocal = localP ? Math.hypot(x - localP.x, y - localP.y) : 200;
    window.StrikeAudio.play('explosion_blast', 'weapon', distToLocal);
    screenShake = Math.min(3.2, Math.max(screenShake, (directHitTargetId ? 3.2 : 2.2) * Math.max(0.2, 1 - distToLocal / 750)));

    // Multi-stage Explosion Animation: bright fireball core flash + twin shockwave rings + gravity shrapnel
    explosionFlashes.push({
      x: x,
      y: y,
      radius: Math.max(26, radius * 0.22),
      maxRadius: Math.max(64, radius * 0.68),
      life: 0.42,
      maxLife: 0.42,
      isDirect: !!directHitTargetId
    });

    explosionRings.push({
      x: x,
      y: y,
      radius: 12,
      maxRadius: Math.max(85, radius * 0.98),
      life: 0.36,
      maxLife: 0.36,
      color: directHitTargetId ? '#FEF08A' : '#F97316'
    });
    if (directHitTargetId) {
      explosionRings.push({
        x: x,
        y: y,
        radius: 6,
        maxRadius: Math.max(60, radius * 0.62),
        life: 0.26,
        maxLife: 0.26,
        color: '#FFFFFF'
      });
      floatingTexts.push({
        x: x,
        y: y - 44,
        text: '💥 DIRECT BOOM!',
        color: '#FDE047',
        life: 0.95
      });
    }

    const particleCount = directHitTargetId ? 38 : 28;
    for (let i = 0; i < particleCount; i++) {
      const ang = Math.random() * Math.PI * 2;
      const spd = 70 + Math.random() * 360;
      const col = i % 4 === 0 ? '#FEF08A' : (i % 3 === 0 ? '#F97316' : (i % 2 === 0 ? '#EF4444' : '#64748B'));
      spawnParticle(x, y, Math.cos(ang) * spd, Math.sin(ang) * spd - 45, col, 0.45 + Math.random() * 0.25, i % 2 === 0);
    }

    players.forEach(function (target) {
      if (target.hp <= 0) return;
      if (attackerTeam !== 0 && attackerTeam === target.team && target.id !== attackerId) return;
      const isDirectHit = !!(directHitTargetId && target.id === directHitTargetId);
      const d = Math.hypot(target.x - x, target.y - y);
      if (isDirectHit || d <= radius) {
        const falloff = isDirectHit ? 1.0 : Math.max(0.25, 1 - (d / radius) * 0.65);
        // Guaranteed lethal blast on direct enemy-body grenade impact
        const dmg = isDirectHit
          ? Math.max(Math.round(maxDamage + 35), Math.ceil(target.hp + (target.shield || 0) + 20))
          : Math.round(maxDamage * falloff);
        const knockAngle = d > 1 ? Math.atan2(target.y - y, target.x - x) : (Math.random() < 0.5 ? -0.6 : -2.5);
        target.vx += Math.cos(knockAngle) * 340 * falloff;
        target.vy += Math.sin(knockAngle) * 340 * falloff - 140;
        applyDamageToSoldier(target, dmg, attackerId, attackerName, weaponLabel, knockAngle, true);
      }
    });
  }

  function applyDamageToSoldier(target, rawDamage, attackerId, attackerName, weaponLabel, hitAngle, isExplosionDamage) {
    if (target.hp <= 0 || target.invulnerableTimerSec > 0) return;
    let remaining = rawDamage;

    if (target.shield > 0) {
      const absorbed = Math.min(target.shield, remaining);
      target.shield -= absorbed;
      remaining -= absorbed;
    }

    target.hp = Math.max(0, target.hp - remaining);
    target.hitFlashTimer = 0.14;
    target.vx += Math.cos(hitAngle || 0) * 65;

    floatingTexts.push({
      x: target.x,
      y: target.y - 36,
      text: '-' + rawDamage,
      color: '#F87171',
      life: 0.65
    });

    for (let i = 0; i < 6; i++) {
      spawnParticle(target.x, target.y, (Math.random() - 0.5) * 160, (Math.random() - 0.5) * 160, '#EF4444', 0.3);
    }

    if (target.hp <= 0) {
      target.deaths += 1;
      target.streak = 0;
      target.respawnTimerSec = 3.0;
      target.vx = 0;
      target.vy = 0;
      target.jetpacking = false;

      // Mini Militia-style dramatic enemy death scream sound!
      const localP = getLocalPlayer();
      const screamDist = localP ? Math.hypot(target.x - localP.x, target.y - localP.y) : 0;
      const attacker = players.find(function (p) { return p.id === attackerId; });
      const killerIsLocal = !!(attacker && attacker.isLocal);
      if (window.StrikeAudio) {
        const effectiveDist = killerIsLocal ? Math.min(screamDist, 140) : screamDist;
        if (window.StrikeAudio.playDeathScream) {
          window.StrikeAudio.playDeathScream(effectiveDist, !!isExplosionDamage);
        } else {
          window.StrikeAudio.play('enemy_death_scream', isExplosionDamage ? 'explosion' : 'sfx', effectiveDist);
        }
      }

      if (attacker && attacker.id !== target.id) {
        attacker.kills += 1;
        attacker.streak += 1;
        attacker.score += 100 + attacker.streak * 25;
        if (attacker.isLocal) {
          setTimeout(function () {
            if (window.StrikeAudio) window.StrikeAudio.play('kill_confirm', 'sfx');
          }, 110);
        }
      }

      // Drop defeated soldier's weapon + grenade pack onto the battlefield (authentic Mini Militia loot!)
      const dropWepId = (target.weaponId && target.weaponId.indexOf('melee_') !== 0)
        ? target.weaponId
        : (target.weaponSlots && target.weaponSlots[0] ? target.weaponSlots[0] : 'ar_heavy');
      spawnDroppedWeapon(
        target.x,
        target.y - 12,
        dropWepId,
        (Math.random() - 0.5) * 165,
        -235,
        target.name
      );
      const grenPool = ['frag', 'plasma', 'gas', 'proxy'];
      const dropGrenType = target.grenadeType || grenPool[Math.floor(Math.random() * grenPool.length)];
      spawnDroppedGrenade(
        target.x + (Math.random() < 0.5 ? -16 : 16),
        target.y - 14,
        dropGrenType,
        2,
        (Math.random() - 0.5) * 140,
        -205
      );

      pushKillFeed(attackerName || 'Soldier', target.name, weaponLabel || 'Strike Rifle');

      // Check victory kill limit
      if (attacker && attacker.kills >= matchConfig.killTarget && matchConfig.mode !== 'PRACTICE') {
        finishMatch('KILL_LIMIT');
      }
    }
  }

  function respawnSoldier(p) {
    const spawns = (currentMap && currentMap.spawns) || [{ x: 400, y: 600 }];
    const sp = spawns[Math.floor(Math.random() * spawns.length)];
    p.x = sp.x;
    p.y = sp.y;
    p.vx = 0;
    p.vy = 0;
    p.hp = p.maxHp;
    p.shield = 25;
    p.fuel = p.maxFuel;
    p.grenadeCount = Math.max(p.grenadeCount, 2);
    p.invulnerableTimerSec = 1.6;
    p.animState = 'RESPAWN';

    // Rotate bot primary weapons on respawn so killing enemies keeps dropping exciting Mini Militia guns
    if (p.isBot && window.StrikeArsenal.getRandomLootWeaponId) {
      const nextBotWep = window.StrikeArsenal.getRandomLootWeaponId(p.weaponSlots[0]);
      p.weaponSlots[0] = nextBotWep;
      p.activeSlotIndex = 0;
      p.weaponId = nextBotWep;
    }

    const wep0 = window.StrikeArsenal.getWeapon(p.weaponSlots[0]);
    const wep1 = window.StrikeArsenal.getWeapon(p.weaponSlots[1]);
    p.magAmmo[0] = wep0.magSize;
    p.reserveAmmo[0] = wep0.reserveAmmo;
    p.magAmmo[1] = wep1.magSize;
    p.reserveAmmo[1] = wep1.reserveAmmo;
  }

  // ---- DROPPED ENEMY WEAPONS, GRENADE LOOT & PARACHUTE AIRDROPS ----
  function spawnDroppedWeapon(x, y, weaponId, vx, vy, sourceLabel) {
    const wep = window.StrikeArsenal.getWeapon(weaponId);
    if (!wep || wep.isMelee) return;
    if (droppedLoot.length >= 24) {
      droppedLoot.shift();
    }
    droppedLoot.push({
      id: 'dl_' + Math.random().toString(36).slice(2, 8),
      kind: 'WEAPON',
      weaponId: wep.id,
      x: x,
      y: y,
      vx: vx || 0,
      vy: vy || -140,
      ttl: 44,
      grounded: false,
      pickupDelay: 0.35,
      sourceLabel: sourceLabel || ''
    });
  }

  function spawnDroppedGrenade(x, y, grenadeType, count, vx, vy) {
    if (droppedLoot.length >= 24) {
      droppedLoot.shift();
    }
    droppedLoot.push({
      id: 'dg_' + Math.random().toString(36).slice(2, 8),
      kind: 'GRENADE',
      grenadeType: grenadeType || 'frag',
      count: count || 2,
      x: x,
      y: y,
      vx: vx || 0,
      vy: vy || -120,
      ttl: 36,
      grounded: false,
      pickupDelay: 0.25
    });
  }

  function updateDroppedLoot(dt) {
    const platforms = interiorPlatforms;
    const localP = getLocalPlayer();
    let closestWepLoot = null;
    let closestDist = 70;

    for (let i = droppedLoot.length - 1; i >= 0; i--) {
      const item = droppedLoot[i];
      item.ttl -= dt;
      if (item.pickupDelay > 0) item.pickupDelay -= dt;
      if (item.ttl <= 0) {
        droppedLoot.splice(i, 1);
        continue;
      }

      if (!item.grounded) {
        item.vy = Math.min(480, item.vy + GRAVITY * 0.92 * dt);
        const prevY = item.y;
        item.x += item.vx * dt;
        item.y += item.vy * dt;
        item.vx *= Math.pow(0.22, dt);

        if (item.x < mapBounds.left + 16) { item.x = mapBounds.left + 16; item.vx = Math.abs(item.vx) * 0.5; }
        if (item.x > mapBounds.right - 16) { item.x = mapBounds.right - 16; item.vx = -Math.abs(item.vx) * 0.5; }
        if (item.y >= mapBounds.bottom - 12) {
          item.y = mapBounds.bottom - 12;
          item.vy = 0;
          item.vx = 0;
          item.grounded = true;
        } else {
          for (let pIdx = 0; pIdx < platforms.length; pIdx++) {
            const box = platforms[pIdx];
            if (
              item.x > box.x + 4 &&
              item.x < box.x + box.w - 4 &&
              prevY + 12 <= box.y + 8 &&
              item.y + 12 >= box.y
            ) {
              item.y = box.y - 12;
              if (Math.abs(item.vy) > 95) {
                item.vy = -item.vy * 0.34;
                item.vx *= 0.65;
              } else {
                item.vy = 0;
                item.vx = 0;
                item.grounded = true;
              }
              break;
            }
          }
        }
      }

      if (item.pickupDelay > 0) continue;

      // Auto-collect grenade packs on touch
      if (item.kind === 'GRENADE') {
        let collected = false;
        for (let j = 0; j < players.length; j++) {
          const p = players[j];
          if (p.hp <= 0) continue;
          if (Math.hypot(p.x - item.x, p.y - item.y) <= 40) {
            const gSpec = window.StrikeArsenal.GRENADES[item.grenadeType] || window.StrikeArsenal.GRENADES.frag;
            if (p.grenadeCount <= 0 || item.grenadeType !== 'frag') {
              p.grenadeType = gSpec.id;
            }
            p.grenadeCount = Math.min(8, p.grenadeCount + (item.count || 2));
            if (p.isLocal) {
              window.StrikeAudio.play('pickup_item', 'sfx');
            }
            floatingTexts.push({
              x: p.x,
              y: p.y - 44,
              text: '+' + (item.count || 2) + ' ' + gSpec.name.split(' ')[0] + ' 💣',
              color: gSpec.glowColor || '#F97316',
              life: 1.15
            });
            collected = true;
            break;
          }
        }
        if (collected) {
          droppedLoot.splice(i, 1);
        }
        continue;
      }

      // Track closest dropped weapon for local player one-tap EQUIP button
      if (item.kind === 'WEAPON' && localP && localP.hp > 0) {
        const d = Math.hypot(localP.x - item.x, localP.y - item.y);
        if (d < closestDist) {
          closestDist = d;
          closestWepLoot = item;
        }
      }
    }

    nearbyLootItem = closestWepLoot;
  }

  function equipNearbyLoot() {
    const p = getLocalPlayer();
    if (!p || p.hp <= 0 || !nearbyLootItem || nearbyLootItem.kind !== 'WEAPON') return false;
    const idx = droppedLoot.indexOf(nearbyLootItem);
    if (idx < 0) return false;

    const newWep = window.StrikeArsenal.getWeapon(nearbyLootItem.weaponId);
    if (!newWep || newWep.isMelee) return false;

    // Swap into active non-melee slot (slot 0 or slot 1)
    const targetSlot = p.activeSlotIndex === 1 ? 1 : 0;
    const oldWepId = p.weaponSlots[targetSlot];

    droppedLoot.splice(idx, 1);
    nearbyLootItem = null;

    if (oldWepId && oldWepId !== newWep.id) {
      const tossDir = Math.cos(p.aimAngle) >= 0 ? -1 : 1;
      spawnDroppedWeapon(p.x + tossDir * 14, p.y - 10, oldWepId, tossDir * 125, -175, 'Dropped');
    }

    p.weaponSlots[targetSlot] = newWep.id;
    p.activeSlotIndex = targetSlot;
    p.weaponId = newWep.id;
    p.magAmmo[targetSlot] = newWep.magSize;
    p.reserveAmmo[targetSlot] = newWep.reserveAmmo;
    p.reloadTimerMs = 0;
    p.animState = 'WEAPON_SWITCH';

    window.StrikeAudio.play('pickup_item', 'sfx');
    window.StrikeAudio.play('reload_clip', 'weapon');
    floatingTexts.push({
      x: p.x,
      y: p.y - 48,
      text: '🔫 EQUIPPED ' + newWep.name,
      color: '#FDE047',
      life: 1.4
    });
    updateHudDom();
    return true;
  }

  function spawnSupplyDrop() {
    if (!currentMap || supplyDrops.length >= 2) return;
    const minX = mapBounds.left + 260;
    const maxX = mapBounds.right - 260;
    const dropX = minX + Math.random() * Math.max(200, maxX - minX);
    const isGrenadeCrate = Math.random() < 0.34;
    const highTierGuns = [
      'hvy_rpg', 'snp_barrett', 'hvy_minigun', 'spc_saw_launcher', 'smg_dual_uzi',
      'hvy_grenade_launcher', 'spc_flame', 'snp_bolt', 'ar_scar', 'hvy_railgun',
      'pistol_magnum', 'snp_dragunov', 'sg_riot', 'spc_tesla'
    ];
    const grenTypes = ['frag', 'plasma', 'gas', 'proxy'];
    const weaponId = highTierGuns[Math.floor(Math.random() * highTierGuns.length)];
    const grenadeType = grenTypes[Math.floor(Math.random() * grenTypes.length)];

    supplyDrops.push({
      x: dropX,
      y: mapBounds.top + 35,
      vy: 78,
      swayPhase: Math.random() * Math.PI * 2,
      kind: isGrenadeCrate ? 'GRENADE' : 'WEAPON',
      weaponId: weaponId,
      grenadeType: grenadeType
    });

    const label = isGrenadeCrate
      ? ('🪂 GRENADE AIRDROP (' + grenadeType.toUpperCase() + ')')
      : ('🪂 GUN AIRDROP: ' + window.StrikeArsenal.getWeapon(weaponId).name);
    floatingTexts.push({
      x: dropX,
      y: mapBounds.top + 95,
      text: label,
      color: '#38BDF8',
      life: 2.2
    });
  }

  function updateSupplyDrops(dt) {
    supplyDropTimer -= dt;
    if (supplyDropTimer <= 0) {
      supplyDropTimer = 13.5 + Math.random() * 3.5;
      spawnSupplyDrop();
    }

    const platforms = interiorPlatforms;
    for (let i = supplyDrops.length - 1; i >= 0; i--) {
      const sd = supplyDrops[i];
      sd.swayPhase += dt * 2.6;
      const prevY = sd.y;
      sd.x += Math.sin(sd.swayPhase) * 28 * dt;
      sd.y += sd.vy * dt;

      let landed = false;
      if (sd.y >= mapBounds.bottom - 18) {
        sd.y = mapBounds.bottom - 18;
        landed = true;
      } else {
        for (let j = 0; j < platforms.length; j++) {
          const box = platforms[j];
          if (sd.x > box.x + 12 && sd.x < box.x + box.w - 12 && prevY + 16 <= box.y + 8 && sd.y + 16 >= box.y) {
            sd.y = box.y - 16;
            landed = true;
            break;
          }
        }
      }

      if (landed) {
        if (sd.kind === 'GRENADE') {
          spawnDroppedGrenade(sd.x, sd.y - 4, sd.grenadeType, 3, 0, -90);
        } else {
          spawnDroppedWeapon(sd.x, sd.y - 4, sd.weaponId, 0, -90, 'Airdrop');
        }
        for (let k = 0; k < 12; k++) {
          spawnParticle(sd.x, sd.y - 10, (Math.random() - 0.5) * 180, -60 - Math.random() * 120, k % 2 === 0 ? '#FDE047' : '#38BDF8', 0.55, true);
        }
        supplyDrops.splice(i, 1);
      }
    }
  }

  // ---- PICKUPS & POWER-UPS ----
  function updatePickups(dt) {
    pickups.forEach(function (pk) {
      if (!pk.active) {
        pk.respawnTimerMs -= dt * 1000;
        if (pk.respawnTimerMs <= 0) {
          pk.active = true;
        }
        return;
      }

      for (let i = 0; i < players.length; i++) {
        const p = players[i];
        if (p.hp <= 0) continue;
        if (Math.hypot(p.x - pk.x, p.y - pk.y) <= 36) {
          applyPickupToSoldier(p, pk);
          break;
        }
      }
    });
  }

  function applyPickupToSoldier(p, pk) {
    const spec = window.StrikeArsenal.PICKUP_TYPES[pk.type] || window.StrikeArsenal.PICKUP_TYPES.HEALTH;
    pk.active = false;
    pk.respawnTimerMs = spec.respawnMs || 14000;

    if (p.isLocal) {
      window.StrikeAudio.play('pickup_item', 'sfx');
    }

    if (pk.type === 'HEALTH') {
      p.hp = Math.min(p.maxHp, p.hp + 50);
    } else if (pk.type === 'SHIELD') {
      p.shield = Math.min(100, (p.shield || 0) + 75);
    } else if (pk.type === 'AMMO') {
      const w0 = window.StrikeArsenal.getWeapon(p.weaponSlots[0]);
      const w1 = window.StrikeArsenal.getWeapon(p.weaponSlots[1]);
      p.magAmmo[0] = w0.magSize;
      p.reserveAmmo[0] = w0.reserveAmmo;
      p.magAmmo[1] = w1.magSize;
      p.reserveAmmo[1] = w1.reserveAmmo;
    } else if (pk.type === 'GRENADE') {
      p.grenadeCount = Math.min(6, p.grenadeCount + 2);
    } else if (pk.type === 'SPEED') {
      p.speedBoostTimer = 12.0;
      p.fuel = p.maxFuel;
    } else if (pk.type === 'DAMAGE') {
      p.damageBoostTimer = 12.0;
    } else if (pk.type === 'WEAPON_CRATE' && pk.weaponId) {
      const newWep = window.StrikeArsenal.getWeapon(pk.weaponId);
      p.weaponSlots[0] = newWep.id;
      p.activeSlotIndex = 0;
      p.weaponId = newWep.id;
      p.magAmmo[0] = newWep.magSize;
      p.reserveAmmo[0] = newWep.reserveAmmo;
    }

    floatingTexts.push({
      x: p.x,
      y: p.y - 42,
      text: spec.label,
      color: spec.color || '#34D399',
      life: 1.1
    });
  }

  // ---- INTELLIGENT AI BOTS (Default: NOOB Friendly Bots) ----
  function updateBotAi(bot, dt) {
    const ai = bot.aiState;
    ai.thinkTimer -= dt;
    ai.grenadeCooldown = Math.max(0, ai.grenadeCooldown - dt);
    if (typeof ai.firePauseTimer !== 'number') ai.firePauseTimer = 0.8;
    ai.firePauseTimer -= dt;

    // Find closest enemy
    let closestEnemy = null;
    let minDist = 99999;
    players.forEach(function (other) {
      if (other.id === bot.id || other.hp <= 0) return;
      if (bot.team !== 0 && bot.team === other.team) return;
      const d = Math.hypot(other.x - bot.x, other.y - bot.y);
      if (d < minDist) {
        minDist = d;
        closestEnemy = other;
      }
    });

    // ── Tactical goals: survive (health), re-arm (better gun / ammo), dodge grenades, reload in cover ──
    const goal = chooseBotGoal(bot, closestEnemy, minDist);
    if (goal) {
      const gdx = goal.x - bot.x, gdy = goal.y - bot.y;
      ai.strafeDir = Math.abs(gdx) > 12 ? Math.sign(gdx) : 0;
      ai.wantJetpack = gdy < -50 || (goal.flee && bot.fuel > 30);
      if (goal.flee) ai.strafeDir = goal.dir;
      ai.thinkTimer = Math.max(ai.thinkTimer, 0.25);
      if (goal.loot && Math.hypot(gdx, gdy) < 34) botEquipLoot(bot, goal.loot);
    }

    if (!closestEnemy) {
      if (goal) applyBotMovement(bot, ai, dt, (bot.botDifficulty || matchConfig.botDifficulty || 'NOOB'));
      return;
    }

    const dx = closestEnemy.x - bot.x;
    const dy = closestEnemy.y - bot.y;
    const targetAngle = Math.atan2(dy, dx);

    const diff = bot.botDifficulty || matchConfig.botDifficulty || 'NOOB';
    const isNoob = diff === 'NOOB' || diff === 'EASY';

    // Wide aim error & slow reaction for Noob bots so players can enjoy relaxed tactical gunfights
    const aimSpread = diff === 'HARD' ? 0.08 : diff === 'MEDIUM' ? 0.22 : 0.44;

    if (ai.thinkTimer <= 0 && !goal) {
      ai.thinkTimer = isNoob ? (1.15 + Math.random() * 0.55) : (diff === 'MEDIUM' ? 0.72 : 0.42);
      ai.strafeDir = Math.abs(dx) > 320 ? Math.sign(dx) : (Math.random() < 0.45 ? 0 : (Math.random() < 0.5 ? -1 : 1));
      ai.wantJetpack = dy < -140 || (bot.fuel > 75 && Math.random() < (isNoob ? 0.22 : 0.40));
      ai.desiredAim = targetAngle + (Math.random() - 0.5) * aimSpread;
    }

    if (typeof ai.desiredAim === 'number') {
      // Shortest-path angular interpolation (prevents +/-PI 360-degree spin bug!)
      const angleDiff = Math.atan2(Math.sin(ai.desiredAim - bot.aimAngle), Math.cos(ai.desiredAim - bot.aimAngle));
      bot.aimAngle += angleDiff * Math.min(1, dt * (isNoob ? 3.2 : 6.0));
    } else {
      bot.aimAngle = targetAngle + (Math.random() - 0.5) * aimSpread;
    }

    applyBotMovement(bot, ai, dt, diff);

    // Tactical reload when the magazine runs low and no one is close
    const wepNow = window.StrikeArsenal.getWeapon(bot.weaponId);
    if (!wepNow.isMelee && bot.reloadTimerMs <= 0 && minDist > 420 &&
        bot.magAmmo[bot.activeSlotIndex] < wepNow.magSize * 0.35 && bot.reserveAmmo[bot.activeSlotIndex] > 0) {
      startReload(bot);
    }

    // Only fire if enemy is within sight range, line-of-sight is clear (not blocked by a wall), and burst pause expired
    const maxShootDist = isNoob ? 560 : 780;
    if (minDist < maxShootDist && ai.firePauseTimer <= 0 && hasLineOfSight(bot.x, bot.y - 6, closestEnemy.x, closestEnemy.y - 6)) {
      tryFireWeapon(bot);
      if (isNoob && Math.random() < 0.48) {
        ai.firePauseTimer = 0.65 + Math.random() * 0.65;
      } else if (diff === 'MEDIUM' && Math.random() < 0.25) {
        ai.firePauseTimer = 0.35;
      }
    }

    if (!isNoob && minDist < 440 && minDist > 140 && ai.grenadeCooldown <= 0 && bot.grenadeCount > 0) {
      ai.grenadeCooldown = 9.5;
      throwGrenade(bot);
    }
  }

  function applyBotMovement(bot, ai, dt, diff) {
    // Unstick bots cleanly if blocked against a solid wall
    if (Math.abs(ai.strafeDir) > 0 && Math.abs(bot.vx) < 4 && bot.onGround && Math.random() < 0.08) {
      bot.vy = JUMP_VELOCITY * 0.92;
      bot.onGround = false;
    }
    const moveFactor = diff === 'NOOB' ? 0.52 : diff === 'EASY' ? 0.64 : diff === 'MEDIUM' ? 0.78 : 0.90;
    const targetBotVx = ai.strafeDir * MOVE_SPEED * moveFactor;
    bot.vx += (targetBotVx - bot.vx) * Math.min(1, 9.5 * dt);

    if (bot.fuel <= 1) bot.jetLocked = true;
    if (bot.jetLocked && bot.fuel >= 25) bot.jetLocked = false;
    if (ai.wantJetpack && !bot.jetLocked && bot.fuel > 4) {
      bot.jetpacking = true;
      bot.vy += JETPACK_THRUST * 0.85 * dt;
      if (bot.vy < MAX_RISE_SPEED) bot.vy = MAX_RISE_SPEED;
      bot.fuel = Math.max(0, bot.fuel - 24 * dt);
    } else {
      bot.jetpacking = false;
    }
  }

  function weaponPower(wepId) {
    const w = window.StrikeArsenal.getWeapon(wepId);
    if (!w || w.isMelee) return 0;
    return (w.damage * (w.pellets || 1) * 1000) / Math.max(60, w.fireRateMs || 300) + (w.explosiveRadius ? 60 : 0);
  }

  function chooseBotGoal(bot, enemy, enemyDist) {
    const ai = bot.aiState;
    const diff = bot.botDifficulty || matchConfig.botDifficulty || 'NOOB';
    const smart = diff === 'MEDIUM' || diff === 'HARD';
    // 1. Dodge live enemy grenades
    for (let i = 0; i < grenades.length; i++) {
      const g = grenades[i];
      if (g.ownerId === bot.id || (bot.team !== 0 && g.ownerTeam === bot.team)) continue;
      const d = Math.hypot(g.x - bot.x, g.y - bot.y);
      if (d < (smart ? 170 : 110)) return { x: bot.x, y: bot.y, flee: true, dir: g.x > bot.x ? -1 : 1 };
    }
    // keep a committed goal briefly to avoid dithering
    if (ai.goal && ai.goalTimer > 0) {
      ai.goalTimer -= FIXED_DT;
      if (ai.goal.pk && !ai.goal.pk.active) ai.goal = null;
      else if (ai.goal.loot && droppedLoot.indexOf(ai.goal.loot) === -1) ai.goal = null;
      if (ai.goal) return ai.goal;
    }
    ai.goal = null;
    const busy = enemy && enemyDist < (smart ? 260 : 200);
    // 2. Heal / shield up when hurt
    if (bot.hp < (smart ? 50 : 35) && !busy) {
      let best = null, bestD = 1100;
      pickups.forEach(function (pk) {
        if (!pk.active || (pk.type !== 'HEALTH' && pk.type !== 'SHIELD')) return;
        const d = Math.hypot(pk.x - bot.x, pk.y - bot.y);
        if (d < bestD) { bestD = d; best = pk; }
      });
      if (best) { ai.goal = { x: best.x, y: best.y, pk: best }; ai.goalTimer = 2.5; return ai.goal; }
    }
    // 3. Re-arm: grab a clearly better dropped weapon, or ammo when dry
    const curPower = weaponPower(bot.weaponSlots[0]);
    const dry = (bot.magAmmo[0] || 0) + (bot.reserveAmmo[0] || 0) <= 0;
    if (!busy || dry) {
      let best = null, bestScore = 0;
      for (let i = 0; i < droppedLoot.length; i++) {
        const l = droppedLoot[i];
        if (l.kind !== 'WEAPON' || (l.pickupDelay || 0) > 0) continue;
        const d = Math.hypot(l.x - bot.x, l.y - bot.y);
        if (d > 650) continue;
        const gain = weaponPower(l.weaponId) - curPower * (dry ? 0 : 1.15);
        const score = gain / (1 + d / 250);
        if (gain > 0 && score > bestScore) { bestScore = score; best = l; }
      }
      if (best) { ai.goal = { x: best.x, y: best.y, loot: best }; ai.goalTimer = 2.0; return ai.goal; }
      if (dry) {
        let bestA = null, bestD = 1200;
        pickups.forEach(function (pk) {
          if (!pk.active || (pk.type !== 'AMMO' && pk.type !== 'WEAPON_CRATE')) return;
          const d = Math.hypot(pk.x - bot.x, pk.y - bot.y);
          if (d < bestD) { bestD = d; bestA = pk; }
        });
        if (bestA) { ai.goal = { x: bestA.x, y: bestA.y, pk: bestA }; ai.goalTimer = 2.5; return ai.goal; }
      }
    }
    return null;
  }

  function botEquipLoot(bot, loot) {
    const idx = droppedLoot.indexOf(loot);
    if (idx < 0 || loot.kind !== 'WEAPON') return;
    const newWep = window.StrikeArsenal.getWeapon(loot.weaponId);
    if (!newWep || newWep.isMelee) return;
    droppedLoot.splice(idx, 1);
    const oldId = bot.weaponSlots[0];
    if (oldId && oldId !== newWep.id) spawnDroppedWeapon(bot.x, bot.y - 10, oldId, (Math.random() - 0.5) * 120, -170, 'Dropped');
    bot.weaponSlots[0] = newWep.id;
    bot.activeSlotIndex = 0;
    bot.weaponId = newWep.id;
    bot.magAmmo[0] = newWep.magSize;
    bot.reserveAmmo[0] = newWep.reserveAmmo;
    bot.reloadTimerMs = 0;
    bot.aiState.goal = null;
  }

  // ---- REMOTE 6-PLAYER NETWORK PACKET HANDLER (Online Firestore & Bluetooth RFCOMM) ----
  function handleRemoteNetworkPacket(source, packet) {
    if (!packet) return;
    if (packet.type === 'ROSTER' && Array.isArray(packet.payloadJson)) {
      window.__strikeConnectedPeers = packet.payloadJson;
      return;
    }
    const state = packet.payloadJson
      ? (typeof packet.payloadJson === 'string' ? JSON.parse(packet.payloadJson) : packet.payloadJson)
      : packet;
    if (!state || !state.id || state.id === localPlayerId) return;

    let remoteP = players.find(function (p) { return p.id === state.id; });
    if (!remoteP && players.length < 6) {
      // Replace an AI bot slot or add up to 6 players
      const botIdx = players.findIndex(function (p) { return p.isBot; });
      const newP = createSoldier({
        id: state.id,
        name: state.name || 'Remote Soldier',
        isLocal: false,
        isBot: false,
        team: state.team || 0,
        x: state.x || 400,
        y: state.y || 600,
        primaryWeapon: state.weaponId || 'ar_strike'
      });
      if (botIdx >= 0) {
        players[botIdx] = newP;
      } else {
        players.push(newP);
      }
      remoteP = newP;
    }

    if (remoteP) {
      remoteP.name = state.name || remoteP.name;
      remoteP.x = state.x;
      remoteP.y = state.y;
      remoteP.vx = state.vx || 0;
      remoteP.vy = state.vy || 0;
      remoteP.aimAngle = state.aimAngle || 0;
      remoteP.hp = typeof state.hp === 'number' ? state.hp : remoteP.hp;
      remoteP.shield = typeof state.shield === 'number' ? state.shield : remoteP.shield;
      remoteP.weaponId = state.weaponId || remoteP.weaponId;
      remoteP.animState = state.animState || remoteP.animState;
      remoteP.jetpacking = !!state.jetpacking;
      remoteP.kills = typeof state.kills === 'number' ? state.kills : remoteP.kills;
      remoteP.deaths = typeof state.deaths === 'number' ? state.deaths : remoteP.deaths;
      remoteP.score = typeof state.score === 'number' ? state.score : remoteP.score;
    }
  }

  // ---- CAMERA & AUTHENTIC MINI MILITIA COLORFUL RENDERING ----
  function buildMapPatterns(map) {
    if (!ctx || !map) return null;
    function makeTile(size, drawFn) {
      const c = document.createElement('canvas');
      c.width = size;
      c.height = size;
      const g = c.getContext('2d');
      drawFn(g, size);
      return ctx.createPattern(c, 'repeat');
    }

    const baseFill = map.platformFill || '#784826';
    const steelFill = map.steelFill || '#475569';
    const style = map.platformStyle || 'earth_steel';

    const earthPattern = makeTile(128, function (g, s) {
      g.fillStyle = baseFill;
      g.fillRect(0, 0, s, s);

      if (style === 'stone_brick') {
        // Classic Mini Militia Catacombs weathered dungeon masonry
        const rowH = 32;
        for (let r = 0; r < 4; r++) {
          const offset = (r % 2) * 32;
          for (let col = -1; col < 3; col++) {
            const bx = col * 64 + offset;
            const by = r * rowH;
            g.fillStyle = (r + col) % 2 === 0 ? 'rgba(255,255,255,0.06)' : 'rgba(0,0,0,0.12)';
            g.fillRect(bx + 2, by + 2, 60, rowH - 4);
            g.fillStyle = 'rgba(255,255,255,0.10)';
            g.fillRect(bx + 3, by + 3, 58, 3);
            g.strokeStyle = 'rgba(15,23,42,0.48)';
            g.lineWidth = 2;
            g.strokeRect(bx + 1, by + 1, 62, rowH - 2);
          }
        }
        // Subtle dungeon moss flecks
        g.fillStyle = 'rgba(132, 204, 22, 0.22)';
        g.fillRect(14, 30, 12, 4);
        g.fillRect(82, 62, 16, 4);
        g.fillRect(42, 94, 10, 4);
      } else if (style === 'sandstone') {
        // Desert Canyon stratified terracotta & sandstone rock bands
        g.fillStyle = 'rgba(254, 240, 138, 0.14)';
        g.fillRect(0, 10, s, 9);
        g.fillRect(0, 62, s, 12);
        g.fillRect(0, 104, s, 7);
        g.fillStyle = 'rgba(124, 45, 18, 0.24)';
        g.fillRect(0, 32, s, 11);
        g.fillRect(0, 84, s, 10);
        g.strokeStyle = 'rgba(69, 26, 3, 0.28)';
        g.lineWidth = 1.6;
        g.beginPath();
        g.moveTo(22, 16); g.lineTo(36, 44); g.lineTo(28, 66);
        g.moveTo(92, 54); g.lineTo(108, 86); g.lineTo(96, 114);
        g.stroke();
      } else if (style === 'snow_ice') {
        // Snow Blind faceted alpine glacier ice blocks
        g.fillStyle = 'rgba(224, 242, 254, 0.16)';
        g.beginPath();
        g.moveTo(0, 0); g.lineTo(64, 0); g.lineTo(38, 64); g.lineTo(0, 48);
        g.closePath();
        g.fill();
        g.fillStyle = 'rgba(15, 23, 42, 0.14)';
        g.beginPath();
        g.moveTo(64, 64); g.lineTo(128, 36); g.lineTo(128, 128); g.lineTo(54, 128);
        g.closePath();
        g.fill();
        g.strokeStyle = 'rgba(255, 255, 255, 0.28)';
        g.lineWidth = 2;
        g.beginPath();
        g.moveTo(14, 108); g.lineTo(54, 68);
        g.moveTo(76, 52); g.lineTo(116, 12);
        g.stroke();
      } else if (style === 'cyber_deck') {
        // Orbital Neon Station titanium tech panels + cyan circuitry
        g.strokeStyle = 'rgba(45, 212, 191, 0.24)';
        g.lineWidth = 1.5;
        g.strokeRect(4, 4, 56, 56);
        g.strokeRect(68, 4, 56, 56);
        g.strokeRect(4, 68, 56, 56);
        g.strokeRect(68, 68, 56, 56);
        g.fillStyle = 'rgba(56, 189, 248, 0.26)';
        g.fillRect(14, 30, 36, 3);
        g.fillRect(78, 94, 36, 3);
        g.beginPath();
        g.arc(32, 96, 4, 0, Math.PI * 2);
        g.arc(96, 32, 4, 0, Math.PI * 2);
        g.fill();
      } else {
        // Classic Mini Militia Outpost rich layered earth & embedded pebbles
        g.fillStyle = 'rgba(0, 0, 0, 0.14)';
        g.fillRect(0, 22, s, 8);
        g.fillRect(0, 68, s, 10);
        g.fillRect(0, 106, s, 7);
        g.fillStyle = 'rgba(254, 215, 170, 0.10)';
        g.fillRect(10, 10, 28, 8);
        g.fillRect(72, 44, 34, 9);
        g.fillRect(24, 86, 30, 8);
        // Embedded organic stones with top highlight
        const rocks = [
          [22, 36, 9, 6], [68, 20, 11, 7], [104, 52, 10, 7],
          [38, 78, 12, 7], [86, 98, 10, 6], [16, 114, 8, 5]
        ];
        rocks.forEach(function (rk) {
          g.fillStyle = 'rgba(30, 20, 14, 0.36)';
          g.beginPath();
          g.ellipse(rk[0], rk[1], rk[2], rk[3], 0.15, 0, Math.PI * 2);
          g.fill();
          g.fillStyle = 'rgba(255, 237, 213, 0.16)';
          g.beginPath();
          g.ellipse(rk[0] - 2, rk[1] - 2, rk[2] * 0.55, rk[3] * 0.45, 0.15, 0, Math.PI * 2);
          g.fill();
        });
      }
    });

    const steelPattern = makeTile(128, function (g, s) {
      g.fillStyle = steelFill;
      g.fillRect(0, 0, s, s);
      // Brushed metallic plate seams
      g.fillStyle = 'rgba(255, 255, 255, 0.08)';
      g.fillRect(0, 0, s, 8);
      g.fillRect(0, 64, s, 8);
      g.fillStyle = 'rgba(2, 6, 23, 0.22)';
      g.fillRect(0, 56, s, 8);
      g.fillRect(0, 120, s, 8);
      g.strokeStyle = 'rgba(15, 23, 42, 0.48)';
      g.lineWidth = 2;
      g.strokeRect(1, 1, 62, 62);
      g.strokeRect(65, 1, 62, 62);
      g.strokeRect(1, 65, 62, 62);
      g.strokeRect(65, 65, 62, 62);

      // Structural X-girder embossing inside steel panels
      g.strokeStyle = 'rgba(15, 23, 42, 0.24)';
      g.lineWidth = 3;
      g.beginPath();
      g.moveTo(8, 8); g.lineTo(56, 56);
      g.moveTo(56, 8); g.lineTo(8, 56);
      g.moveTo(72, 72); g.lineTo(120, 120);
      g.moveTo(120, 72); g.lineTo(72, 120);
      g.stroke();

      // Specular corner rivets
      g.fillStyle = 'rgba(226, 232, 240, 0.52)';
      [9, 55, 73, 119].forEach(function (rx) {
        [9, 55, 73, 119].forEach(function (ry) {
          g.beginPath();
          g.arc(rx, ry, 2.2, 0, Math.PI * 2);
          g.fill();
        });
      });
    });

    const caveWallPattern = makeTile(96, function (g, s) {
      // Warmer, brighter Mini Militia bunker bricks (old near-black wall made the arena gloomy)
      g.fillStyle = style === 'steel_girder' ? '#3B4A63' : '#6B4A33';
      g.fillRect(0, 0, s, s);
      g.fillStyle = style === 'steel_girder' ? 'rgba(148,163,184,0.10)' : 'rgba(251,191,36,0.08)';
      for (let r = 0; r < 3; r++) g.fillRect((r % 2) * 24 + 4, r * 32 + 4, 40, 10);
      g.strokeStyle = 'rgba(28, 16, 10, 0.55)';
      g.lineWidth = 2;
      for (let r = 0; r < 3; r++) {
        const off = (r % 2) * 24;
        g.strokeRect(off, r * 32, 48, 32);
        g.strokeRect(off - 48, r * 32, 48, 32);
        g.strokeRect(off + 48, r * 32, 48, 32);
      }
      g.fillStyle = 'rgba(255, 255, 255, 0.04)';
      g.fillRect(8, 8, 22, 6);
      g.fillRect(54, 42, 24, 6);
    });

    return { earth: earthPattern, steel: steelPattern, caveWall: caveWallPattern };
  }

  function updateCamera(dt) {
    const localP = getLocalPlayer();
    if (!localP || !currentMap) return;
    const wep = window.StrikeArsenal.getWeapon(localP.weaponId);
    const sc = window.StrikeArsenal.getWeaponScope ? window.StrikeArsenal.getWeaponScope(wep) : null;

    // Authentic Mini Militia Scope: smooth exponential camera zoom & look-ahead (zero jitter)
    let targetZoom = scopeZoomActive
      ? (sc && sc.viewScale ? sc.viewScale : (1.0 / (wep.zoomFactor || 1.25)))
      : 1.0;
    const zoomEase = 1 - Math.exp(-8.5 * dt);
    targetZoom *= BASE_CAMERA_ZOOM;
    camera.zoom += (targetZoom - camera.zoom) * zoomEase;

    const viewW = window.innerWidth / camera.zoom;
    const viewH = window.innerHeight / camera.zoom;

    const lookDist = scopeZoomActive ? (sc && sc.lookAheadPx ? sc.lookAheadPx : 190) : 64;
    const rawLookX = Math.cos(localP.aimAngle) * lookDist;
    const rawLookY = Math.sin(localP.aimAngle) * (lookDist * 0.65);
    const lookEase = 1 - Math.exp(-7.5 * dt);
    camera.lookX += (rawLookX - camera.lookX) * lookEase;
    camera.lookY += (rawLookY - camera.lookY) * lookEase;

    const targetX = localP.x + camera.lookX - viewW / 2;
    const targetY = localP.y + camera.lookY - viewH / 2;

    const followEase = 1 - Math.exp(-12.0 * dt);
    camera.x += (targetX - camera.x) * followEase;
    camera.y += (targetY - camera.y) * followEase;

    camera.x = Math.max(0, Math.min(Math.max(0, currentMap.width - viewW), camera.x));
    if (window.StrikeAudio && window.StrikeAudio.setListener) window.StrikeAudio.setListener(localP.x, viewW);
    camera.y = Math.max(0, Math.min(Math.max(0, currentMap.height - viewH), camera.y));
  }

  function renderWorld() {
    const w = window.innerWidth;
    const h = window.innerHeight;
    ctx.clearRect(0, 0, w, h);

    // 1. Cached Multi-Stop Sky Gradient (zero per-frame gradient allocation)
    const skyKey = w + 'x' + h + '_' + currentMap.id;
    if (_cachedSkyKey !== skyKey || !_cachedSkyGrad) {
      const skyGrad = ctx.createLinearGradient(0, 0, 0, h);
      skyGrad.addColorStop(0, currentMap.skyTop || '#2563EB');
      skyGrad.addColorStop(0.55, currentMap.skyMid || currentMap.skyBottom || '#38BDF8');
      skyGrad.addColorStop(1, currentMap.skyBottom || '#DCFCE7');
      _cachedSkyGrad = skyGrad;
      _cachedSkyKey = skyKey;
    }
    ctx.fillStyle = _cachedSkyGrad;
    ctx.fillRect(0, 0, w, h);

    // Subtle sinusoidal micro-tremor on major explosions only (applied consistently so platforms never jitter vs background)
    const shakeX = screenShake > 0.15 ? Math.sin(elapsedSec * 52) * screenShake : 0;
    const shakeY = screenShake > 0.15 ? Math.cos(elapsedSec * 44) * screenShake * 0.7 : 0;

    ctx.save();
    if (shakeX !== 0 || shakeY !== 0) {
      ctx.translate(shakeX, shakeY);
    }

    // 2. Parallax Sun/Planet, Clouds, Hills/Skylines/Caverns
    drawParallaxBackground(w, h);

    ctx.save();
    const renderCamX = Math.round(camera.x * 2) / 2;
    const renderCamY = Math.round(camera.y * 2) / 2;
    ctx.scale(camera.zoom, camera.zoom);
    ctx.translate(-renderCamX, -renderCamY);

    // 3. Underground Cave / Bunker Interior Backdrop Zones
    drawCaveZones();

    // 4. Decorative Mini Militia Props (Behind Soldiers)
    drawMapProps();

    // 5. Textured Solid Map Platforms, Turf, Snow, Steel & Hazard Strips
    drawMapPlatforms();

    // 6. Map Powerups, Ground Dropped Enemy Guns & Parachute Supply Drops
    drawPickups();
    drawDroppedLoot();
    drawSupplyDrops();

    // 7. Toxic Gas Clouds & Live Grenades
    drawGasClouds();
    drawGrenades();

    // 8. All 6 Soldiers
    players.forEach(function (p) {
      window.StrikeCharacterRenderer.drawSoldier(ctx, p, elapsedSec, false);
    });

    // 9. Bullets, Spinning Saw Blades & Rockets
    drawBullets();

    // 10. Explosions, Jetpack Smoke & Floating Callouts
    drawParticlesAndFloatingTexts();

    ctx.restore();
    ctx.restore();

    // 11. Per-Gun Realistic Mini Militia Optical Scope Overlay (Screen Space)
    drawScopeOverlay(w, h);

    // 12. Minimap Radar
    drawMinimapRadar(w, h);
  }

  function drawParallaxBackground(w, h) {
    const amb = currentMap.ambientType || 'outpost';
    ctx.save();

    // 1. Celestial Body & Sky Atmosphere
    if (amb === 'orbital') {
      // Twinkling deep-space starfield + cosmic nebula + ringed gas giant
      const neb = ctx.createRadialGradient(w * 0.28, h * 0.32, 20, w * 0.28, h * 0.32, w * 0.42);
      neb.addColorStop(0, 'rgba(56, 189, 248, 0.22)');
      neb.addColorStop(0.5, 'rgba(99, 102, 241, 0.12)');
      neb.addColorStop(1, 'rgba(15, 23, 42, 0)');
      ctx.fillStyle = neb;
      ctx.fillRect(0, 0, w, h);

      ctx.fillStyle = '#F8FAFC';
      for (let i = 0; i < 48; i++) {
        const sx = ((i * 197 + 43) - camera.x * 0.04) % (w + 40);
        const sy = ((i * 89 + 21) % Math.max(120, h * 0.78));
        ctx.globalAlpha = 0.35 + 0.55 * Math.sin(elapsedSec * 2.2 + i);
        ctx.fillRect(sx < 0 ? sx + w + 40 : sx, sy, i % 3 === 0 ? 2.6 : 1.5, i % 3 === 0 ? 2.6 : 1.5);
      }
      ctx.globalAlpha = 0.92;
      const px = w * 0.78 - (camera.x * 0.03) % 140;
      const py = h * 0.24;
      const pGrad = ctx.createRadialGradient(px - 16, py - 14, 8, px, py, 56);
      pGrad.addColorStop(0, '#67E8F9');
      pGrad.addColorStop(0.58, '#4F46E5');
      pGrad.addColorStop(1, '#1E1B4B');
      ctx.fillStyle = pGrad;
      ctx.beginPath();
      ctx.arc(px, py, 54, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = 'rgba(103, 232, 249, 0.62)';
      ctx.lineWidth = 6.5;
      ctx.beginPath();
      ctx.ellipse(px, py + 4, 92, 17, -0.22, 0, Math.PI * 2);
      ctx.stroke();

      // Distant orbital station truss silhouettes
      ctx.fillStyle = '#0F172A';
      ctx.globalAlpha = 0.55;
      const orbShift = -(camera.x * 0.10) % 420;
      for (let x = orbShift - 420; x < w + 420; x += 420) {
        ctx.fillRect(x + 80, h * 0.62, 180, 14);
        ctx.fillRect(x + 150, h * 0.44, 24, h * 0.56);
        ctx.fillStyle = '#2DD4BF';
        ctx.fillRect(x + 156, h * 0.50, 12, 6);
        ctx.fillRect(x + 156, h * 0.58, 12, 6);
        ctx.fillStyle = '#0F172A';
      }
    } else if (amb === 'cave') {
      // Underground Catacombs vaulted stone columns, ceiling stalactites & warm torch glow pools
      ctx.fillStyle = currentMap.hillFar || '#312E81';
      ctx.globalAlpha = 0.62;
      const shift1 = -(camera.x * 0.10) % 340;
      for (let x = shift1 - 340; x < w + 340; x += 340) {
        // Stalactites hanging from upper cavern ceiling
        ctx.beginPath();
        ctx.moveTo(x, 0);
        ctx.lineTo(x + 48, h * 0.28);
        ctx.lineTo(x + 96, 0);
        ctx.lineTo(x + 134, h * 0.19);
        ctx.lineTo(x + 178, 0);
        ctx.closePath();
        ctx.fill();
        // Distant stone vault pillar
        ctx.fillRect(x + 205, 0, 56, h);
      }
      // Subtle ambient torch glow halos in background tunnels
      const glowShift = -(camera.x * 0.18) % 380;
      for (let gx = glowShift - 190; gx < w + 380; gx += 380) {
        const gy = h * 0.56;
        const gGrad = ctx.createRadialGradient(gx, gy, 8, gx, gy, 110);
        gGrad.addColorStop(0, 'rgba(251, 146, 60, 0.24)');
        gGrad.addColorStop(1, 'rgba(251, 146, 60, 0)');
        ctx.globalAlpha = 1;
        ctx.fillStyle = gGrad;
        ctx.beginPath();
        ctx.arc(gx, gy, 110, 0, Math.PI * 2);
        ctx.fill();
      }
    } else {
      // Daylight / Sunset Sun & Cartoon Layered Clouds
      const isSunset = amb === 'hightower';
      const sunX = w * 0.76 - (camera.x * 0.022);
      const sunY = isSunset ? h * 0.34 : h * 0.19;
      const sunR = isSunset ? 64 : 44;
      const sunGrad = ctx.createRadialGradient(sunX, sunY, 8, sunX, sunY, sunR * 2.4);
      sunGrad.addColorStop(0, '#FEF9C3');
      sunGrad.addColorStop(0.32, isSunset ? '#FB923C' : '#FDE047');
      sunGrad.addColorStop(1, 'rgba(253, 224, 71, 0)');
      ctx.fillStyle = sunGrad;
      ctx.beginPath();
      ctx.arc(sunX, sunY, sunR * 2.4, 0, Math.PI * 2);
      ctx.fill();

      // Fluffy layered Mini Militia clouds
      const cloudShift = -(camera.x * 0.065 + elapsedSec * 8) % 440;
      for (let cx = cloudShift - 440; cx < w + 440; cx += 440) {
        const cy = h * 0.16 + ((Math.abs(Math.floor(cx)) % 3) * 26);
        ctx.fillStyle = isSunset ? 'rgba(254, 215, 170, 0.48)' : 'rgba(255, 255, 255, 0.72)';
        ctx.beginPath();
        ctx.arc(cx, cy, 24, 0, Math.PI * 2);
        ctx.arc(cx + 26, cy - 11, 31, 0, Math.PI * 2);
        ctx.arc(cx + 58, cy - 3, 25, 0, Math.PI * 2);
        ctx.arc(cx + 80, cy + 4, 18, 0, Math.PI * 2);
        ctx.fill();
      }
    }

    // 2. Map-Specific Multi-Layer Parallax Scenery
    const farColor = currentMap.hillFar || currentMap.horizonColor || '#34D399';
    const nearColor = currentMap.hillNear || '#16A34A';

    if (amb === 'hightower') {
      // Sunset Skyscraper Skyline WITH Lit Windows & Blinking Rooftop Beacons
      const shift1 = -(camera.x * 0.11) % 320;
      ctx.globalAlpha = 0.72;
      for (let x = shift1 - 320; x < w + 320; x += 320) {
        ctx.fillStyle = farColor;
        ctx.fillRect(x, h * 0.36, 76, h * 0.64);
        ctx.fillRect(x + 86, h * 0.24, 92, h * 0.76);
        ctx.fillRect(x + 190, h * 0.42, 108, h * 0.58);
        // Rooftop antenna + blinking red aviation light
        ctx.fillRect(x + 130, h * 0.16, 3, h * 0.09);
        if (Math.sin(elapsedSec * 4 + x) > 0) {
          ctx.fillStyle = '#EF4444';
          ctx.beginPath();
          ctx.arc(x + 131.5, h * 0.16, 3, 0, Math.PI * 2);
          ctx.fill();
        }
        // Lit office windows
        ctx.fillStyle = 'rgba(253, 224, 71, 0.42)';
        for (let wy = h * 0.29; wy < h * 0.75; wy += 18) {
          for (let wx = x + 96; wx < x + 168; wx += 18) {
            if (((Math.floor(wx + wy) % 3) !== 0)) ctx.fillRect(wx, wy, 9, 9);
          }
        }
      }
      const shift2 = -(camera.x * 0.22) % 360;
      ctx.globalAlpha = 0.85;
      for (let x = shift2 - 360; x < w + 360; x += 360) {
        ctx.fillStyle = nearColor;
        ctx.fillRect(x + 12, h * 0.52, 98, h * 0.48);
        ctx.fillRect(x + 128, h * 0.42, 118, h * 0.58);
        ctx.fillRect(x + 264, h * 0.58, 82, h * 0.42);
        ctx.fillStyle = 'rgba(56, 189, 248, 0.28)';
        for (let wy = h * 0.48; wy < h * 0.86; wy += 20) {
          ctx.fillRect(x + 142, wy, 22, 8);
          ctx.fillRect(x + 178, wy, 22, 8);
          ctx.fillRect(x + 212, wy, 20, 8);
        }
      }
    } else if (amb === 'foundry') {
      // Bootcamp Cargo Foundry: Industrial Warehouses, Gantry Cranes & Smokestacks
      const shift1 = -(camera.x * 0.12) % 420;
      ctx.globalAlpha = 0.65;
      for (let x = shift1 - 420; x < w + 420; x += 420) {
        ctx.fillStyle = farColor;
        // Sawtooth factory roof
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.lineTo(x, h * 0.56);
        ctx.lineTo(x + 70, h * 0.46);
        ctx.lineTo(x + 70, h * 0.56);
        ctx.lineTo(x + 140, h * 0.46);
        ctx.lineTo(x + 140, h * 0.56);
        ctx.lineTo(x + 210, h * 0.56);
        ctx.lineTo(x + 210, h);
        ctx.closePath();
        ctx.fill();
        // Smokestack + yellow cargo crane boom
        ctx.fillRect(x + 245, h * 0.34, 24, h * 0.66);
        ctx.strokeStyle = '#F59E0B';
        ctx.lineWidth = 4;
        ctx.beginPath();
        ctx.moveTo(x + 310, h);
        ctx.lineTo(x + 335, h * 0.30);
        ctx.lineTo(x + 415, h * 0.24);
        ctx.moveTo(x + 335, h * 0.30);
        ctx.lineTo(x + 360, h);
        ctx.stroke();
      }
      const shift2 = -(camera.x * 0.22) % 360;
      ctx.fillStyle = nearColor;
      ctx.globalAlpha = 0.72;
      for (let x = shift2 - 360; x < w + 360; x += 360) {
        ctx.fillRect(x + 18, h * 0.68, 126, h * 0.32);
        ctx.fillRect(x + 178, h * 0.60, 144, h * 0.40);
      }
    } else if (amb === 'snow') {
      // Snow Blind: Dramatic Jagged Snow-Capped Alpine Peaks + Live Drifting Snowfall
      ctx.globalAlpha = 0.80;
      const shift1 = -(camera.x * 0.11) % 420;
      for (let x = shift1 - 420; x < w + 420; x += 420) {
        ctx.fillStyle = farColor;
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.lineTo(x + 195, h * 0.28);
        ctx.lineTo(x + 420, h);
        ctx.closePath();
        ctx.fill();
        // Crisp bright snow cap
        ctx.fillStyle = '#F8FAFC';
        ctx.beginPath();
        ctx.moveTo(x + 195, h * 0.28);
        ctx.lineTo(x + 135, h * 0.49);
        ctx.lineTo(x + 172, h * 0.44);
        ctx.lineTo(x + 198, h * 0.51);
        ctx.lineTo(x + 252, h * 0.47);
        ctx.closePath();
        ctx.fill();
      }
      ctx.fillStyle = nearColor;
      ctx.globalAlpha = 0.78;
      const shift2 = -(camera.x * 0.22) % 360;
      for (let x = shift2 - 360; x < w + 360; x += 360) {
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.lineTo(x + 165, h * 0.56);
        ctx.lineTo(x + 360, h);
        ctx.closePath();
        ctx.fill();
      }
      // Live ambient alpine snowfall
      ctx.fillStyle = 'rgba(255, 255, 255, 0.78)';
      for (let s = 0; s < 32; s++) {
        const fx = ((s * 137 + elapsedSec * (18 + (s % 4) * 7) - camera.x * 0.25) % (w + 40) + w + 40) % (w + 40) - 20;
        const fy = ((s * 73 + elapsedSec * (34 + (s % 5) * 9)) % (h + 20));
        ctx.beginPath();
        ctx.arc(fx, fy, 1.5 + (s % 3) * 0.7, 0, Math.PI * 2);
        ctx.fill();
      }
    } else if (amb === 'desert') {
      // So Long Desert Canyon: Terraced Sandstone Buttes, Pyramids & Rolling Dunes
      ctx.globalAlpha = 0.72;
      const shift1 = -(camera.x * 0.10) % 440;
      for (let x = shift1 - 440; x < w + 440; x += 440) {
        ctx.fillStyle = farColor;
        // Flat-top desert mesa butte
        ctx.beginPath();
        ctx.moveTo(x + 10, h);
        ctx.lineTo(x + 64, h * 0.44);
        ctx.lineTo(x + 196, h * 0.44);
        ctx.lineTo(x + 250, h);
        ctx.closePath();
        ctx.fill();
        // Distant sunlit pyramid
        ctx.beginPath();
        ctx.moveTo(x + 250, h);
        ctx.lineTo(x + 345, h * 0.52);
        ctx.lineTo(x + 440, h);
        ctx.closePath();
        ctx.fill();
      }
      ctx.fillStyle = nearColor;
      ctx.globalAlpha = 0.78;
      const shift2 = -(camera.x * 0.22) % 380;
      for (let x = shift2 - 380; x < w + 380; x += 380) {
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.quadraticCurveTo(x + 190, h * 0.56, x + 380, h);
        ctx.closePath();
        ctx.fill();
      }
    } else if (amb !== 'cave' && amb !== 'orbital') {
      // Classic Mini Militia Outpost: Distant Misty Peaks + Lush Rolling Green Hills + Pine Silhouettes
      ctx.fillStyle = 'rgba(14, 116, 144, 0.30)';
      const shift0 = -(camera.x * 0.06) % 520;
      for (let x = shift0 - 520; x < w + 520; x += 520) {
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.lineTo(x + 220, h * 0.30);
        ctx.lineTo(x + 520, h);
        ctx.closePath();
        ctx.fill();
      }
      ctx.fillStyle = farColor;
      ctx.globalAlpha = 0.74;
      const shift1 = -(camera.x * 0.13) % 440;
      for (let x = shift1 - 440; x < w + 440; x += 440) {
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.quadraticCurveTo(x + 220, h * 0.36, x + 440, h);
        ctx.closePath();
        ctx.fill();
      }
      ctx.fillStyle = nearColor;
      ctx.globalAlpha = 0.80;
      const shift2 = -(camera.x * 0.24) % 360;
      for (let x = shift2 - 360; x < w + 360; x += 360) {
        ctx.beginPath();
        ctx.moveTo(x, h);
        ctx.quadraticCurveTo(x + 180, h * 0.54, x + 360, h);
        ctx.closePath();
        ctx.fill();
      }
    }
    ctx.restore();
  }

  function drawCaveZones() {
    const zones = (currentMap && currentMap.caveZones) || [];
    if (!zones.length) return;
    const viewW = window.innerWidth / camera.zoom;
    const viewH = window.innerHeight / camera.zoom;
    const minVisX = camera.x - 60;
    const maxVisX = camera.x + viewW + 60;
    const minVisY = camera.y - 60;
    const maxVisY = camera.y + viewH + 60;
    const isIndustrial = currentMap.platformStyle === 'steel_girder' || currentMap.platformStyle === 'hazard_steel';

    ctx.save();
    for (let i = 0; i < zones.length; i++) {
      const z = zones[i];
      if (z.x + z.w < minVisX || z.x > maxVisX || z.y + z.h < minVisY || z.y > maxVisY) continue;

      // Textured masonry / concrete underground bunker backdrop
      ctx.fillStyle = (mapPatterns && mapPatterns.caveWall) ? mapPatterns.caveWall : 'rgba(24, 20, 18, 0.88)';
      ctx.fillRect(z.x, z.y, z.w, z.h);

      // Depth vignette inside cave walls
      const grad = ctx.createLinearGradient(z.x, z.y, z.x, z.y + z.h);
      grad.addColorStop(0, 'rgba(2, 6, 23, 0.34)');
      grad.addColorStop(0.5, 'rgba(2, 6, 23, 0.04)');
      grad.addColorStop(1, 'rgba(2, 6, 23, 0.26)');
      ctx.fillStyle = grad;
      ctx.fillRect(z.x, z.y, z.w, z.h);

      // Timber or riveted steel bunker support columns + crossbeam
      ctx.fillStyle = isIndustrial ? '#334155' : '#5C2D12';
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 2;
      for (let bx = z.x + 28; bx < z.x + z.w - 24; bx += 220) {
        ctx.fillRect(bx, z.y, 18, z.h);
        ctx.strokeRect(bx, z.y, 18, z.h);
      }
      ctx.fillRect(z.x, z.y, z.w, 14);
      ctx.strokeRect(z.x, z.y, z.w, 14);

      // Warm hanging overhead bunker lamps casting soft light cones (classic Mini Militia Outpost feel!)
      for (let lx = z.x + 138; lx < z.x + z.w - 80; lx += 240) {
        const cone = ctx.createLinearGradient(lx, z.y + 14, lx, z.y + Math.min(210, z.h));
        cone.addColorStop(0, 'rgba(254, 240, 138, 0.24)');
        cone.addColorStop(1, 'rgba(254, 240, 138, 0)');
        ctx.fillStyle = cone;
        ctx.beginPath();
        ctx.moveTo(lx - 14, z.y + 14);
        ctx.lineTo(lx + 14, z.y + 14);
        ctx.lineTo(lx + 78, z.y + Math.min(210, z.h));
        ctx.lineTo(lx - 78, z.y + Math.min(210, z.h));
        ctx.closePath();
        ctx.fill();

        ctx.fillStyle = '#475569';
        ctx.fillRect(lx - 10, z.y + 10, 20, 6);
        ctx.fillStyle = '#FEF08A';
        ctx.beginPath();
        ctx.arc(lx, z.y + 17, 4.5, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    ctx.restore();
  }

  function drawMapProps() {
    const props = (currentMap && currentMap.props) || [];
    if (!props.length) return;
    const viewW = window.innerWidth / camera.zoom;
    const viewH = window.innerHeight / camera.zoom;
    const minVisX = camera.x - 140;
    const maxVisX = camera.x + viewW + 140;
    const minVisY = camera.y - 160;
    const maxVisY = camera.y + viewH + 140;

    ctx.save();
    for (let i = 0; i < props.length; i++) {
      const pr = props[i];
      if (pr.x < minVisX || pr.x > maxVisX || pr.y < minVisY || pr.y > maxVisY) continue;
      const s = pr.s || 1.0;
      ctx.save();
      ctx.translate(pr.x, pr.y);
      ctx.scale(s, s);
      ctx.lineJoin = 'round';

      if (pr.type === 'tree') {
        // Shaded comic-outlined Mini Militia jungle tree
        ctx.fillStyle = '#78350F';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 2.2;
        ctx.fillRect(-10, -78, 20, 78);
        ctx.strokeRect(-10, -78, 20, 78);
        ctx.fillStyle = '#15803D';
        ctx.beginPath();
        ctx.arc(0, -92, 38, 0, Math.PI * 2);
        ctx.arc(-28, -74, 26, 0, Math.PI * 2);
        ctx.arc(28, -74, 26, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#22C55E';
        ctx.beginPath();
        ctx.arc(-8, -100, 22, 0, Math.PI * 2);
        ctx.arc(16, -86, 18, 0, Math.PI * 2);
        ctx.fill();
      } else if (pr.type === 'pine') {
        ctx.fillStyle = '#78350F';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 2;
        ctx.fillRect(-7, -36, 14, 36);
        ctx.strokeRect(-7, -36, 14, 36);
        for (let t = 0; t < 3; t++) {
          ctx.fillStyle = t === 0 ? '#0D9488' : '#0F766E';
          ctx.beginPath();
          ctx.moveTo(0, -120 + t * 24);
          ctx.lineTo(-35 + t * 4, -64 + t * 22);
          ctx.lineTo(35 - t * 4, -64 + t * 22);
          ctx.closePath();
          ctx.fill();
          ctx.stroke();
        }
        ctx.fillStyle = '#F8FAFC';
        ctx.beginPath();
        ctx.moveTo(0, -120);
        ctx.lineTo(-16, -94);
        ctx.lineTo(0, -98);
        ctx.lineTo(16, -94);
        ctx.closePath();
        ctx.fill();
      } else if (pr.type === 'palm') {
        ctx.strokeStyle = '#451A03';
        ctx.lineWidth = 14;
        ctx.beginPath();
        ctx.moveTo(0, 0);
        ctx.quadraticCurveTo(14, -46, 6, -92);
        ctx.stroke();
        ctx.strokeStyle = '#B45309';
        ctx.lineWidth = 9;
        ctx.stroke();
        ctx.fillStyle = '#16A34A';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 1.6;
        for (let a = -2.4; a <= 0.8; a += 0.64) {
          ctx.beginPath();
          ctx.ellipse(6 + Math.cos(a) * 24, -92 + Math.sin(a) * 14, 24, 7, a, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
        }
      } else if (pr.type === 'bush') {
        ctx.fillStyle = '#166534';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.arc(-16, -12, 16, 0, Math.PI * 2);
        ctx.arc(16, -12, 16, 0, Math.PI * 2);
        ctx.arc(0, -20, 20, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#4ADE80';
        ctx.beginPath();
        ctx.arc(-4, -22, 10, 0, Math.PI * 2);
        ctx.fill();
      } else if (pr.type === 'crate') {
        // Classic Mini Militia Wooden Supply Crate with steel corner brackets
        ctx.fillStyle = '#B45309';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 2.4;
        ctx.fillRect(-20, -40, 40, 40);
        ctx.strokeRect(-20, -40, 40, 40);
        ctx.fillStyle = '#D97706';
        ctx.fillRect(-16, -36, 32, 32);
        ctx.strokeStyle = '#78350F';
        ctx.lineWidth = 3;
        ctx.beginPath();
        ctx.moveTo(-16, -36); ctx.lineTo(16, -4);
        ctx.moveTo(16, -36); ctx.lineTo(-16, -4);
        ctx.stroke();
        ctx.fillStyle = '#475569';
        ctx.fillRect(-20, -40, 7, 7);
        ctx.fillRect(13, -40, 7, 7);
        ctx.fillRect(-20, -7, 7, 7);
        ctx.fillRect(13, -7, 7, 7);
      } else if (pr.type === 'sandbag') {
        ctx.fillStyle = '#D6B78D';
        ctx.strokeStyle = '#451A03';
        ctx.lineWidth = 1.9;
        [[-16, -7], [0, -7], [16, -7], [-8, -17], [8, -17]].forEach(function (bag) {
          ctx.beginPath();
          ctx.ellipse(bag[0], bag[1], 11.5, 6.2, 0, 0, Math.PI * 2);
          ctx.fill();
          ctx.stroke();
          ctx.fillStyle = 'rgba(255,255,255,0.22)';
          ctx.fillRect(bag[0] - 5, bag[1] - 3, 10, 2);
          ctx.fillStyle = '#D6B78D';
        });
      } else if (pr.type === 'torch') {
        ctx.fillStyle = '#334155';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 1.6;
        ctx.fillRect(-3.5, -24, 7, 24);
        ctx.strokeRect(-3.5, -24, 7, 24);
        ctx.fillRect(-7, -26, 14, 5);
        const flicker = 0.85 + Math.sin(elapsedSec * 16 + pr.x) * 0.18;
        const glow = ctx.createRadialGradient(0, -34, 3, 0, -34, 56 * flicker);
        glow.addColorStop(0, 'rgba(254, 240, 138, 0.90)');
        glow.addColorStop(0.42, 'rgba(249, 115, 22, 0.48)');
        glow.addColorStop(1, 'rgba(249, 115, 22, 0)');
        ctx.fillStyle = glow;
        ctx.beginPath();
        ctx.arc(0, -34, 56 * flicker, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#F97316';
        ctx.beginPath();
        ctx.arc(0, -31, 8.5 * flicker, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#FEF08A';
        ctx.beginPath();
        ctx.arc(0, -30, 4.8 * flicker, 0, Math.PI * 2);
        ctx.fill();
      } else if (pr.type === 'radar') {
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 2;
        ctx.fillStyle = '#475569';
        ctx.beginPath();
        ctx.moveTo(-14, 0); ctx.lineTo(-4, -44); ctx.lineTo(4, -44); ctx.lineTo(14, 0);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();
        ctx.save();
        ctx.translate(0, -48);
        ctx.rotate(Math.sin(elapsedSec * 1.4) * 0.55 - 0.35);
        ctx.strokeStyle = '#E2E8F0';
        ctx.lineWidth = 4.5;
        ctx.beginPath();
        ctx.arc(0, 0, 22, -Math.PI * 0.72, Math.PI * 0.72);
        ctx.stroke();
        ctx.fillStyle = '#EF4444';
        ctx.beginPath();
        ctx.arc(10, 0, 3.8, 0, Math.PI * 2);
        ctx.fill();
        ctx.restore();
      } else if (pr.type === 'container') {
        // Multi-colored corrugated Bootcamp cargo shipping container
        ctx.fillStyle = pr.color || '#0284C7';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 2.4;
        ctx.fillRect(-52, -52, 104, 52);
        ctx.strokeRect(-52, -52, 104, 52);
        ctx.fillStyle = 'rgba(255,255,255,0.16)';
        ctx.fillRect(-50, -50, 100, 6);
        ctx.strokeStyle = 'rgba(15, 23, 42, 0.32)';
        ctx.lineWidth = 2;
        for (let cx = -42; cx <= 42; cx += 12) {
          ctx.beginPath();
          ctx.moveTo(cx, -48);
          ctx.lineTo(cx, -4);
          ctx.stroke();
        }
        ctx.fillStyle = '#FEF08A';
        ctx.fillRect(-42, -30, 22, 6);
      } else if (pr.type === 'crystal') {
        const pulse = 0.78 + Math.sin(elapsedSec * 3.5 + pr.x) * 0.16;
        const cGlow = ctx.createRadialGradient(0, -22, 4, 0, -22, 42);
        cGlow.addColorStop(0, 'rgba(56, 189, 248, 0.42)');
        cGlow.addColorStop(1, 'rgba(56, 189, 248, 0)');
        ctx.fillStyle = cGlow;
        ctx.beginPath();
        ctx.arc(0, -22, 42, 0, Math.PI * 2);
        ctx.fill();

        ctx.globalAlpha = pulse;
        ctx.fillStyle = '#38BDF8';
        ctx.strokeStyle = '#0F172A';
        ctx.lineWidth = 1.8;
        ctx.beginPath();
        ctx.moveTo(0, -46);
        ctx.lineTo(-14, -14);
        ctx.lineTo(-7, 0);
        ctx.lineTo(9, 0);
        ctx.lineTo(15, -18);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#E0F2FE';
        ctx.beginPath();
        ctx.moveTo(0, -46);
        ctx.lineTo(-4, -14);
        ctx.lineTo(4, -18);
        ctx.closePath();
        ctx.fill();
      }
      ctx.restore();
    }
    ctx.restore();
  }

  function drawMapPlatforms() {
    const platforms = currentMap.platforms || [];
    const viewW = window.innerWidth / camera.zoom;
    const viewH = window.innerHeight / camera.zoom;
    const minVisX = camera.x - 40;
    const maxVisX = camera.x + viewW + 40;
    const minVisY = camera.y - 40;
    const maxVisY = camera.y + viewH + 40;

    ctx.save();
    const fill = currentMap.platformFill || '#784826';
    const steelFill = currentMap.steelFill || '#475569';
    const topCap = currentMap.topCapColor || currentMap.accentColor || '#22C55E';
    const style = currentMap.platformStyle || 'earth_steel';

    for (let i = 0; i < platforms.length; i++) {
      const p = platforms[i];
      if (p.x + p.w < minVisX || p.x > maxVisX || p.y + p.h < minVisY || p.y > maxVisY) continue;

      const isPerimeter = p.type === 'ceiling' || p.type === 'wall' || p.type === 'ground';
      const isSteel = p.type === 'steel' || p.type === 'cover' || p.type === 'block';

      // Soft cast drop shadow beneath elevated platforms for crisp 2.5D Mini Militia depth
      if (!isPerimeter) {
        ctx.fillStyle = 'rgba(2, 6, 23, 0.24)';
        ctx.fillRect(p.x + 4, p.y + 6, p.w, p.h);
      }

      // Main textured platform body
      ctx.fillStyle = isSteel
        ? (mapPatterns && mapPatterns.steel ? mapPatterns.steel : steelFill)
        : (mapPatterns && mapPatterns.earth ? mapPatterns.earth : fill);
      ctx.fillRect(p.x, p.y, p.w, p.h);

      // Steel Girder Diagonal Truss Struts on steel catwalks
      if (isSteel && p.w >= 120 && p.h <= 64) {
        ctx.strokeStyle = 'rgba(15, 23, 42, 0.36)';
        ctx.lineWidth = 2.4;
        ctx.beginPath();
        const step = Math.max(28, p.h);
        for (let gx = p.x; gx < p.x + p.w - step * 0.5; gx += step) {
          ctx.moveTo(gx, p.y + 8);
          ctx.lineTo(Math.min(p.x + p.w, gx + step), p.y + p.h - 4);
          ctx.moveTo(Math.min(p.x + p.w, gx + step), p.y + 8);
          ctx.lineTo(gx, p.y + p.h - 4);
        }
        ctx.stroke();
      }

      // Inner bottom bevel shadow
      ctx.fillStyle = 'rgba(2, 6, 23, 0.32)';
      ctx.fillRect(p.x, p.y + p.h - 7, p.w, 7);

      // Authentic Theme-Matched Top Surface Caps
      if (p.type !== 'ceiling' && p.type !== 'wall') {
        if (!isSteel && style === 'earth_steel') {
          // Lush Mini Militia Outpost grass turf + scalloped hanging overhang tufts
          ctx.fillStyle = '#15803D';
          ctx.fillRect(p.x, p.y, p.w, 12);
          ctx.fillStyle = topCap;
          ctx.fillRect(p.x, p.y, p.w, 8);
          ctx.fillStyle = '#86EFAC';
          ctx.fillRect(p.x, p.y, p.w, 3);
          // Organic hanging grass scallops along visible slice
          const startX = Math.max(p.x + 8, Math.floor(minVisX / 22) * 22);
          const endX = Math.min(p.x + p.w - 8, maxVisX);
          ctx.fillStyle = topCap;
          for (let gx = startX; gx < endX; gx += 22) {
            ctx.beginPath();
            ctx.arc(gx, p.y + 10, 6.5, 0, Math.PI);
            ctx.fill();
          }
        } else if (!isSteel && style === 'snow_ice') {
          // Pillowy snowdrifts + translucent glacier icicles underneath
          ctx.fillStyle = '#F8FAFC';
          ctx.fillRect(p.x, p.y, p.w, 11);
          ctx.fillStyle = '#BAE6FD';
          ctx.fillRect(p.x, p.y + 8, p.w, 4);
          if (!isPerimeter) {
            const startX = Math.max(p.x + 14, Math.floor(minVisX / 36) * 36);
            const endX = Math.min(p.x + p.w - 14, maxVisX);
            ctx.fillStyle = 'rgba(186, 230, 253, 0.78)';
            for (let ix = startX; ix < endX; ix += 36) {
              ctx.beginPath();
              ctx.moveTo(ix - 5, p.y + p.h);
              ctx.lineTo(ix + 5, p.y + p.h);
              ctx.lineTo(ix, p.y + p.h + 11 + ((ix % 3) * 3));
              ctx.closePath();
              ctx.fill();
            }
          }
        } else if (isSteel && (style === 'hazard_steel' || style === 'steel_girder')) {
          // High Tower / Bootcamp yellow-black hazard warning deck trim
          ctx.fillStyle = '#FACC15';
          ctx.fillRect(p.x, p.y, p.w, 8);
          ctx.fillStyle = '#0F172A';
          const startX = Math.max(p.x, Math.floor(minVisX / 24) * 24);
          const endX = Math.min(p.x + p.w - 8, maxVisX);
          for (let sx = startX; sx < endX; sx += 24) {
            ctx.beginPath();
            ctx.moveTo(sx, p.y + 8);
            ctx.lineTo(sx + 6, p.y);
            ctx.lineTo(sx + 15, p.y);
            ctx.lineTo(sx + 9, p.y + 8);
            ctx.closePath();
            ctx.fill();
          }
        } else if (style === 'cyber_deck') {
          // Glowing cyan plasma trim rail
          ctx.fillStyle = '#00F5D4';
          ctx.fillRect(p.x, p.y, p.w, 5);
          ctx.fillStyle = '#E0F2FE';
          ctx.fillRect(p.x, p.y, p.w, 2);
        } else {
          // Sandstone / Stone Brick sunlit chiseled top rim
          ctx.fillStyle = topCap;
          ctx.fillRect(p.x, p.y, p.w, 8);
          ctx.fillStyle = 'rgba(255, 255, 255, 0.25)';
          ctx.fillRect(p.x, p.y, p.w, 2.5);
        }
      }

      // Bold crisp Mini Militia comic ink outline
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 2.6;
      ctx.strokeRect(p.x, p.y, p.w, p.h);

      // Subtle inner specular highlight border
      ctx.strokeStyle = isSteel ? (currentMap.steelBorder || 'rgba(148,163,184,0.45)') : 'rgba(255,255,255,0.14)';
      ctx.lineWidth = 1.1;
      ctx.strokeRect(p.x + 2, p.y + 2, Math.max(0, p.w - 4), Math.max(0, p.h - 4));
    }
    ctx.restore();
  }

  function drawPickups() {
    pickups.forEach(function (pk) {
      if (!pk.active) return;
      const spec = window.StrikeArsenal.PICKUP_TYPES[pk.type] || window.StrikeArsenal.PICKUP_TYPES.HEALTH;
      const bob = Math.sin(elapsedSec * 4 + pk.x) * 4;
      ctx.save();
      ctx.translate(pk.x, pk.y + bob);

      if (pk.type === 'WEAPON_CRATE' && pk.weaponId && window.StrikeCharacterRenderer && window.StrikeCharacterRenderer.drawDetailedWeapon) {
        const wep = window.StrikeArsenal.getWeapon(pk.weaponId);
        // Glowing tactical weapon pad
        const pulse = 0.55 + 0.35 * Math.sin(elapsedSec * 5 + pk.x);
        ctx.fillStyle = 'rgba(15, 23, 42, 0.82)';
        ctx.strokeStyle = wep.accentColor || wep.color || '#38BDF8';
        ctx.lineWidth = 2.2;
        ctx.beginPath();
        ctx.roundRect ? ctx.roundRect(-28, -16, 56, 30, 8) : ctx.rect(-28, -16, 56, 30);
        ctx.fill();
        ctx.globalAlpha = pulse;
        ctx.stroke();
        ctx.globalAlpha = 1;

        ctx.save();
        ctx.translate(-14, 1);
        window.StrikeCharacterRenderer.drawDetailedWeapon(ctx, wep, { scale: 0.92, timeSec: elapsedSec });
        ctx.restore();

        ctx.font = 'bold 9px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillStyle = '#F8FAFC';
        ctx.fillText(wep.name.substring(0, 15), 0, -21);
      } else {
        ctx.fillStyle = 'rgba(15, 23, 42, 0.90)';
        ctx.strokeStyle = spec.color || '#22C55E';
        ctx.lineWidth = 2.5;
        ctx.beginPath();
        ctx.arc(0, 0, 17, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = spec.color || '#22C55E';
        ctx.font = 'bold 14px sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(spec.icon || '★', 0, 0);
      }
      ctx.restore();
    });
  }

  function drawDroppedLoot() {
    for (let i = 0; i < droppedLoot.length; i++) {
      const item = droppedLoot[i];
      const bob = item.grounded ? Math.sin(elapsedSec * 5 + i) * 3 : 0;
      const isNear = nearbyLootItem && nearbyLootItem.id === item.id;

      ctx.save();
      ctx.translate(item.x, item.y + bob);

      if (item.kind === 'WEAPON') {
        const wep = window.StrikeArsenal.getWeapon(item.weaponId);
        const auraCol = isNear ? '#FDE047' : (wep.accentColor || wep.color || '#38BDF8');

        // Radiant ground loot glow
        const grad = ctx.createRadialGradient(0, 0, 4, 0, 0, isNear ? 34 : 26);
        grad.addColorStop(0, isNear ? 'rgba(253, 224, 71, 0.45)' : 'rgba(56, 189, 248, 0.28)');
        grad.addColorStop(1, 'rgba(15, 23, 42, 0)');
        ctx.fillStyle = grad;
        ctx.beginPath();
        ctx.arc(0, 0, isNear ? 34 : 26, 0, Math.PI * 2);
        ctx.fill();

        // Draw realistic colorful Mini Militia gun sprite
        if (window.StrikeCharacterRenderer && window.StrikeCharacterRenderer.drawDetailedWeapon) {
          ctx.save();
          ctx.translate(-15, 2);
          window.StrikeCharacterRenderer.drawDetailedWeapon(ctx, wep, { scale: 1.05, timeSec: elapsedSec });
          ctx.restore();
        }

        // Floating pill tag above dropped weapon
        ctx.font = 'bold 10px sans-serif';
        ctx.textAlign = 'center';
        const tag = isNear ? ('🤚 EQUIP: ' + wep.name) : wep.name;
        const tw = Math.min(148, ctx.measureText(tag).width + 14);
        ctx.fillStyle = isNear ? 'rgba(16, 185, 129, 0.92)' : 'rgba(2, 6, 23, 0.80)';
        ctx.strokeStyle = auraCol;
        ctx.lineWidth = 1.4;
        ctx.beginPath();
        ctx.roundRect ? ctx.roundRect(-tw / 2, -28, tw, 15, 5) : ctx.rect(-tw / 2, -28, tw, 15);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = isNear ? '#020617' : '#F8FAFC';
        ctx.fillText(tag.substring(0, 22), 0, -17);
      } else if (item.kind === 'GRENADE') {
        const gSpec = window.StrikeArsenal.GRENADES[item.grenadeType] || window.StrikeArsenal.GRENADES.frag;
        ctx.fillStyle = 'rgba(15, 23, 42, 0.85)';
        ctx.strokeStyle = gSpec.glowColor || '#F97316';
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.arc(0, 0, 13, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();

        ctx.fillStyle = gSpec.color || '#16A34A';
        ctx.beginPath();
        ctx.arc(0, 1, 6, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#FEF08A';
        ctx.font = 'bold 9px sans-serif';
        ctx.textAlign = 'center';
        ctx.fillText('+' + (item.count || 2) + ' ' + item.grenadeType.toUpperCase(), 0, -17);
      }
      ctx.restore();
    }
  }

  function drawSupplyDrops() {
    for (let i = 0; i < supplyDrops.length; i++) {
      const sd = supplyDrops[i];
      const sway = Math.sin(sd.swayPhase) * 0.14;
      ctx.save();
      ctx.translate(sd.x, sd.y);
      ctx.rotate(sway);

      // Parachute cords
      ctx.strokeStyle = '#E2E8F0';
      ctx.lineWidth = 1.4;
      ctx.beginPath();
      ctx.moveTo(-26, -38);
      ctx.lineTo(-10, -8);
      ctx.moveTo(26, -38);
      ctx.lineTo(10, -8);
      ctx.moveTo(0, -44);
      ctx.lineTo(0, -8);
      ctx.stroke();

      // Colorful striped Mini Militia parachute canopy
      ctx.fillStyle = sd.kind === 'GRENADE' ? '#EF4444' : '#38BDF8';
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.arc(0, -36, 28, Math.PI, 0);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
      ctx.fillStyle = '#FEF08A';
      ctx.beginPath();
      ctx.arc(0, -36, 12, Math.PI, 0);
      ctx.closePath();
      ctx.fill();

      // Supply crate box
      ctx.fillStyle = sd.kind === 'GRENADE' ? '#991B1B' : '#B45309';
      ctx.strokeStyle = '#FDE047';
      ctx.lineWidth = 2;
      ctx.fillRect(-15, -10, 30, 24);
      ctx.strokeRect(-15, -10, 30, 24);
      ctx.fillStyle = '#FEF08A';
      ctx.font = 'bold 12px sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(sd.kind === 'GRENADE' ? '💣' : '🔫', 0, 7);
      ctx.restore();
    }
  }

  function drawGasClouds() {
    for (let i = 0; i < gasClouds.length; i++) {
      const c = gasClouds[i];
      const alpha = Math.min(1, c.life / Math.min(1.5, c.maxLife)) * 0.48;
      ctx.save();
      const grad = ctx.createRadialGradient(c.x, c.y, 12, c.x, c.y, c.radius);
      grad.addColorStop(0, 'rgba(132, 204, 22, ' + alpha.toFixed(3) + ')');
      grad.addColorStop(0.65, 'rgba(101, 163, 13, ' + (alpha * 0.7).toFixed(3) + ')');
      grad.addColorStop(1, 'rgba(77, 124, 15, 0)');
      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.arc(c.x, c.y, c.radius, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }
  }

  function drawScopeOverlay(w, h) {
    if (!scopeZoomActive) return;
    const localP = getLocalPlayer();
    if (!localP || localP.hp <= 0) return;

    const wep = window.StrikeArsenal.getWeapon(localP.weaponId);
    const sc = window.StrikeArsenal.getWeaponScope ? window.StrikeArsenal.getWeaponScope(wep) : null;
    if (!sc) return;

    const rColor = sc.reticleColor || '#38BDF8';
    const aimDistWorld = Math.min(sc.lookAheadPx * 1.45, Math.max(120, (localP.laserLen || 360) - 24));
    const targetWorldX = localP.x + Math.cos(localP.aimAngle) * aimDistWorld;
    const targetWorldY = localP.y - 6 + Math.sin(localP.aimAngle) * aimDistWorld;
    const sx = (targetWorldX - camera.x) * camera.zoom;
    const sy = (targetWorldY - camera.y) * camera.zoom;

    ctx.save();
    // Subtle cached optical vignette around edges for high-power optics
    if (sc.type === 'SNIPER' || sc.type === 'ACOG') {
      const vigKey = w + 'x' + h + '_' + sc.type;
      if (_cachedVigKey !== vigKey || !_cachedVigGrad) {
        const vig = ctx.createRadialGradient(w / 2, h / 2, Math.min(w, h) * 0.34, w / 2, h / 2, Math.max(w, h) * 0.68);
        vig.addColorStop(0, 'rgba(2, 6, 23, 0)');
        vig.addColorStop(1, sc.type === 'SNIPER' ? 'rgba(2, 6, 23, 0.52)' : 'rgba(2, 6, 23, 0.28)');
        _cachedVigGrad = vig;
        _cachedVigKey = vigKey;
      }
      ctx.fillStyle = _cachedVigGrad;
      ctx.fillRect(0, 0, w, h);
    }

    // Clamp reticle inside visible viewport comfortably
    const rx = Math.max(48, Math.min(w - 48, sx));
    const ry = Math.max(64, Math.min(h - 64, sy));

    ctx.translate(rx, ry);
    ctx.strokeStyle = rColor;
    ctx.fillStyle = rColor;
    ctx.lineWidth = 2;

    if (sc.type === 'SNIPER') {
      // Authentic telescopic Sniper mil-dot reticle
      ctx.beginPath();
      ctx.arc(0, 0, 44, 0, Math.PI * 2);
      ctx.stroke();
      ctx.lineWidth = 1.4;
      ctx.beginPath();
      ctx.moveTo(-64, 0); ctx.lineTo(-8, 0);
      ctx.moveTo(8, 0); ctx.lineTo(64, 0);
      ctx.moveTo(0, -64); ctx.lineTo(0, -8);
      ctx.moveTo(0, 8); ctx.lineTo(0, 64);
      ctx.stroke();
      // Mil-dots
      [-30, -18, 18, 30].forEach(function (t) {
        ctx.fillRect(t - 1, -3, 2, 6);
        ctx.fillRect(-3, t - 1, 6, 2);
      });
      ctx.fillStyle = '#EF4444';
      ctx.beginPath();
      ctx.arc(0, 0, 2.8, 0, Math.PI * 2);
      ctx.fill();
    } else if (sc.type === 'ACOG') {
      // Tactical illuminated chevron + BDC drop ladder
      ctx.beginPath();
      ctx.arc(0, 0, 30, 0, Math.PI * 2);
      ctx.stroke();
      ctx.lineWidth = 2.4;
      ctx.beginPath();
      ctx.moveTo(-9, 6);
      ctx.lineTo(0, -5);
      ctx.lineTo(9, 6);
      ctx.stroke();
      ctx.lineWidth = 1.3;
      ctx.beginPath();
      ctx.moveTo(0, 6); ctx.lineTo(0, 26);
      ctx.moveTo(-7, 13); ctx.lineTo(7, 13);
      ctx.moveTo(-5, 20); ctx.lineTo(5, 20);
      ctx.stroke();
    } else if (sc.type === 'HOLO') {
      ctx.lineWidth = 2.2;
      ctx.beginPath();
      ctx.arc(0, 0, 24, 0, Math.PI * 2);
      ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(-30, 0); ctx.lineTo(-20, 0);
      ctx.moveTo(20, 0); ctx.lineTo(30, 0);
      ctx.moveTo(0, -30); ctx.lineTo(0, -20);
      ctx.moveTo(0, 20); ctx.lineTo(0, 30);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(0, 0, 3, 0, Math.PI * 2);
      ctx.fill();
    } else if (sc.type === 'LAUNCHER') {
      ctx.setLineDash([5, 4]);
      ctx.beginPath();
      ctx.arc(0, 0, 34, 0, Math.PI * 2);
      ctx.stroke();
      ctx.setLineDash([]);
      ctx.beginPath();
      ctx.moveTo(-14, 0); ctx.lineTo(14, 0);
      ctx.moveTo(0, -14); ctx.lineTo(0, 14);
      ctx.stroke();
      [-10, 10, 20].forEach(function (dy, idx) {
        ctx.fillRect(-10 + idx * 2, dy, 20 - idx * 4, 2);
      });
    } else if (sc.type === 'REDDOT') {
      ctx.globalAlpha = 0.65;
      ctx.beginPath();
      ctx.arc(0, 0, 20, 0, Math.PI * 2);
      ctx.stroke();
      ctx.globalAlpha = 1;
      ctx.beginPath();
      ctx.arc(0, 0, 3.6, 0, Math.PI * 2);
      ctx.fill();
    } else {
      // Tactical Iron Brackets
      ctx.beginPath();
      ctx.moveTo(-16, -6); ctx.lineTo(-16, 6);
      ctx.moveTo(16, -6); ctx.lineTo(16, 6);
      ctx.moveTo(-5, 0); ctx.lineTo(5, 0);
      ctx.stroke();
    }
    ctx.restore();

    // Top-center optical telemetry badge
    const rangeMeters = Math.round(aimDistWorld / 14);
    const badgeText = '🔭 ' + sc.label + ' • ' + rangeMeters + 'm';
    ctx.save();
    ctx.font = 'bold 11px sans-serif';
    ctx.textAlign = 'center';
    const bw = ctx.measureText(badgeText).width + 22;
    ctx.fillStyle = 'rgba(2, 6, 23, 0.82)';
    ctx.strokeStyle = rColor;
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    ctx.roundRect ? ctx.roundRect(w / 2 - bw / 2, 54, bw, 22, 999) : ctx.rect(w / 2 - bw / 2, 54, bw, 22);
    ctx.fill();
    ctx.stroke();
    ctx.fillStyle = rColor;
    ctx.fillText(badgeText, w / 2, 69);
    ctx.restore();
  }

  function drawBullets() {
    bullets.forEach(function (b) {
      ctx.save();
      if (b.isSawBlade) {
        // Spinning metallic Mini Militia buzzsaw disc
        ctx.translate(b.x, b.y);
        ctx.rotate(b.rot || elapsedSec * 24);
        ctx.fillStyle = '#E2E8F0';
        ctx.strokeStyle = '#FACC15';
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.arc(0, 0, 8.5, 0, Math.PI * 2);
        ctx.fill();
        ctx.stroke();
        ctx.fillStyle = '#EF4444';
        ctx.beginPath();
        ctx.arc(0, 0, 2.8, 0, Math.PI * 2);
        ctx.fill();
      } else if (b.explosiveRadius > 55) {
        // Warhead / 40mm explosive round
        const ang = Math.atan2(b.vy, b.vx);
        ctx.translate(b.x, b.y);
        ctx.rotate(ang);
        ctx.fillStyle = '#F97316';
        ctx.beginPath();
        ctx.arc(-8, 0, 4.5, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#E2E8F0';
        ctx.fillRect(-5, -3, 12, 6);
        ctx.fillStyle = '#EF4444';
        ctx.beginPath();
        ctx.moveTo(7, -3.5);
        ctx.lineTo(13, 0);
        ctx.lineTo(7, 3.5);
        ctx.closePath();
        ctx.fill();
      } else {
        ctx.strokeStyle = b.color || '#FDE047';
        ctx.lineWidth = b.isFlame ? 6.5 : 3.0;
        ctx.beginPath();
        ctx.moveTo(b.x, b.y);
        ctx.lineTo(b.x - b.vx * 0.025, b.y - b.vy * 0.025);
        ctx.stroke();
      }
      ctx.restore();
    });
  }

  function drawGrenades() {
    grenades.forEach(function (g) {
      ctx.save();
      ctx.translate(g.x, g.y);
      ctx.rotate(g.rot || 0);

      // Blinking fuse warning halo as fuse runs low
      const fuseRatio = Math.max(0, Math.min(1, g.fuseMs / (g.maxFuseMs || 2000)));
      const blink = Math.sin(elapsedSec * (fuseRatio < 0.35 ? 28 : 12)) > 0;
      if (blink) {
        ctx.strokeStyle = g.glowColor || '#F97316';
        ctx.lineWidth = 2.2;
        ctx.globalAlpha = 0.75;
        ctx.beginPath();
        ctx.arc(0, 0, 10.5, 0, Math.PI * 2);
        ctx.stroke();
        ctx.globalAlpha = 1;
      }

      // Metallic grenade body + top striker lever
      ctx.fillStyle = g.color || '#16A34A';
      ctx.strokeStyle = '#0F172A';
      ctx.lineWidth = 1.6;
      ctx.beginPath();
      ctx.arc(0, 0, 6.5, 0, Math.PI * 2);
      ctx.fill();
      ctx.stroke();

      ctx.fillStyle = '#E2E8F0';
      ctx.fillRect(-2, -9.5, 4, 3.5);
      ctx.fillStyle = blink ? '#FEF08A' : (g.glowColor || '#F97316');
      ctx.beginPath();
      ctx.arc(0, 0, 2.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    });
  }

  function spawnParticle(x, y, vx, vy, color, life, useGravity) {
    if (particles.length >= MAX_PARTICLES) {
      particles.shift();
    }
    particles.push({
      x: x,
      y: y,
      vx: vx,
      vy: vy,
      color: color,
      life: life,
      maxLife: life,
      useGravity: !!useGravity
    });
  }

  function updateParticles(dt) {
    for (let i = particles.length - 1; i >= 0; i--) {
      const pt = particles[i];
      if (pt.useGravity) {
        pt.vy += GRAVITY * 0.72 * dt;
      }
      pt.x += pt.vx * dt;
      pt.y += pt.vy * dt;
      pt.life -= dt;
      if (pt.life <= 0) particles.splice(i, 1);
    }
    for (let i = explosionFlashes.length - 1; i >= 0; i--) {
      const ef = explosionFlashes[i];
      ef.life -= dt;
      const prog = 1 - Math.max(0, ef.life / ef.maxLife);
      ef.radius = ef.maxRadius * (0.28 + 0.72 * (1 - Math.pow(1 - prog, 3)));
      if (ef.life <= 0) explosionFlashes.splice(i, 1);
    }
    for (let i = explosionRings.length - 1; i >= 0; i--) {
      const er = explosionRings[i];
      er.life -= dt;
      const prog = 1 - Math.max(0, er.life / er.maxLife);
      er.radius = 12 + (er.maxRadius - 12) * (1 - Math.pow(1 - prog, 3));
      if (er.life <= 0) explosionRings.splice(i, 1);
    }
    for (let i = floatingTexts.length - 1; i >= 0; i--) {
      const ft = floatingTexts[i];
      ft.y -= 28 * dt;
      ft.life -= dt;
      if (ft.life <= 0) floatingTexts.splice(i, 1);
    }
  }

  function drawParticlesAndFloatingTexts() {
    ctx.save();
    // 1. Multi-stage Fireball Core & Smoke Plume Explosion Animation
    for (let i = 0; i < explosionFlashes.length; i++) {
      const ef = explosionFlashes[i];
      const alpha = Math.max(0, ef.life / ef.maxLife);
      const grad = ctx.createRadialGradient(ef.x, ef.y, 2, ef.x, ef.y, Math.max(4, ef.radius));
      grad.addColorStop(0.0, 'rgba(255, 255, 255, ' + (alpha * 0.95).toFixed(3) + ')');
      grad.addColorStop(0.32, 'rgba(253, 224, 71, ' + (alpha * 0.85).toFixed(3) + ')');
      grad.addColorStop(0.68, 'rgba(249, 115, 22, ' + (alpha * 0.58).toFixed(3) + ')');
      grad.addColorStop(1.0, 'rgba(220, 38, 38, 0)');
      ctx.fillStyle = grad;
      ctx.beginPath();
      ctx.arc(ef.x, ef.y, ef.radius, 0, Math.PI * 2);
      ctx.fill();
    }

    // 2. Expanding Shockwave Blast Rings
    for (let i = 0; i < explosionRings.length; i++) {
      const er = explosionRings[i];
      const alpha = Math.max(0, er.life / er.maxLife);
      ctx.globalAlpha = alpha * 0.85;
      ctx.strokeStyle = er.color || '#F97316';
      ctx.lineWidth = Math.max(2, 7 * alpha);
      ctx.beginPath();
      ctx.arc(er.x, er.y, er.radius, 0, Math.PI * 2);
      ctx.stroke();

      ctx.globalAlpha = alpha * 0.22;
      ctx.fillStyle = '#FACC15';
      ctx.fill();
    }

    // 3. Pooled Combat Sparks, Fire & Shrapnel Particles
    for (let i = 0; i < particles.length; i++) {
      const pt = particles[i];
      ctx.globalAlpha = Math.max(0, pt.life / pt.maxLife);
      ctx.fillStyle = pt.color;
      ctx.beginPath();
      ctx.arc(pt.x, pt.y, pt.useGravity ? 4.0 : 3.2, 0, Math.PI * 2);
      ctx.fill();
    }

    // 4. Floating Damage & Direct Boom Callouts
    ctx.font = 'bold 12px sans-serif';
    ctx.textAlign = 'center';
    for (let i = 0; i < floatingTexts.length; i++) {
      const ft = floatingTexts[i];
      ctx.globalAlpha = Math.max(0, Math.min(1, ft.life));
      ctx.fillStyle = ft.color;
      ctx.fillText(ft.text, ft.x, ft.y);
    }
    ctx.restore();
  }

  function drawMinimapRadar(screenW) {
    if (!currentMap) return;
    const mapW = 164;
    const mapH = 90;
    const x0 = screenW - mapW - 12;
    const y0 = 52;

    ctx.save();
    // Premium Tactical Glass Frame
    ctx.fillStyle = 'rgba(2, 6, 23, 0.86)';
    ctx.strokeStyle = 'rgba(16, 185, 129, 0.82)';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.roundRect ? ctx.roundRect(x0, y0, mapW, mapH, 10) : ctx.rect(x0, y0, mapW, mapH);
    ctx.fill();
    ctx.stroke();

    // Header Bar inside Radar
    ctx.fillStyle = 'rgba(16, 185, 129, 0.18)';
    ctx.fillRect(x0 + 1, y0 + 1, mapW - 2, 15);
    ctx.fillStyle = '#34D399';
    ctx.font = 'bold 9px sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText('📡 RADAR • ' + (currentMap.name || 'ARENA').substring(0, 18), x0 + 6, y0 + 11);

    const innerY = y0 + 16;
    const innerH = mapH - 17;
    const sx = mapW / currentMap.width;
    const sy = innerH / currentMap.height;

    // Subtle Radar Grid Lines
    ctx.strokeStyle = 'rgba(56, 189, 248, 0.10)';
    ctx.lineWidth = 1;
    for (let gx = 1; gx < 4; gx++) {
      ctx.beginPath();
      ctx.moveTo(x0 + (mapW / 4) * gx, innerY);
      ctx.lineTo(x0 + (mapW / 4) * gx, innerY + innerH);
      ctx.stroke();
    }
    for (let gy = 1; gy < 3; gy++) {
      ctx.beginPath();
      ctx.moveTo(x0, innerY + (innerH / 3) * gy);
      ctx.lineTo(x0 + mapW, innerY + (innerH / 3) * gy);
      ctx.stroke();
    }

    // Solid Map Walls & Platforms
    ctx.fillStyle = 'rgba(148, 163, 184, 0.55)';
    (currentMap.platforms || []).forEach(function (pl) {
      ctx.fillRect(x0 + pl.x * sx, innerY + pl.y * sy, Math.max(2, pl.w * sx), Math.max(2, pl.h * sy));
    });

    // Active Weapon & Power-up Pickups + Dropped Enemy Loot & Airdrops
    pickups.forEach(function (pk) {
      if (!pk.active) return;
      ctx.fillStyle = pk.type === 'WEAPON_CRATE' ? '#38BDF8' : '#A855F7';
      ctx.fillRect(x0 + pk.x * sx - 1.5, innerY + pk.y * sy - 1.5, 3, 3);
    });
    droppedLoot.forEach(function (dl) {
      ctx.fillStyle = dl.kind === 'WEAPON' ? '#FDE047' : '#F97316';
      ctx.fillRect(x0 + dl.x * sx - 1.5, innerY + dl.y * sy - 1.5, 3, 3);
    });
    supplyDrops.forEach(function (sd) {
      ctx.fillStyle = '#00F5D4';
      ctx.fillRect(x0 + sd.x * sx - 2, innerY + sd.y * sy - 2, 4, 4);
    });

    // Camera Viewport Indicator Box
    const viewW = (window.innerWidth / camera.zoom) * sx;
    const viewH = (window.innerHeight / camera.zoom) * sy;
    ctx.strokeStyle = 'rgba(250, 204, 21, 0.55)';
    ctx.lineWidth = 1.1;
    ctx.strokeRect(
      Math.max(x0, x0 + camera.x * sx),
      Math.max(innerY, innerY + camera.y * sy),
      Math.min(mapW, viewW),
      Math.min(innerH, viewH)
    );

    // Live Soldier Blips + Direction Cone for Local Player
    const localP = getLocalPlayer();
    players.forEach(function (p) {
      if (p.hp <= 0) return;
      const bx = x0 + p.x * sx;
      const by = innerY + p.y * sy;
      const isAlly = localP && p.team !== 0 && p.team === localP.team && !p.isLocal;

      if (p.isLocal) {
        // Direction line
        ctx.strokeStyle = '#34D399';
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.moveTo(bx, by);
        ctx.lineTo(bx + Math.cos(p.aimAngle) * 9, by + Math.sin(p.aimAngle) * 9);
        ctx.stroke();

        // Pulsing outer ring
        ctx.strokeStyle = 'rgba(16, 185, 129, 0.75)';
        ctx.lineWidth = 1.2;
        ctx.beginPath();
        ctx.arc(bx, by, 5 + Math.sin(elapsedSec * 7) * 1.2, 0, Math.PI * 2);
        ctx.stroke();
      }

      ctx.fillStyle = p.isLocal ? '#10B981' : isAlly ? '#38BDF8' : '#F43F5E';
      ctx.beginPath();
      ctx.arc(bx, by, p.isLocal ? 3.5 : 2.8, 0, Math.PI * 2);
      ctx.fill();
    });

    ctx.restore();
  }

  // ---- HUD & SCOREBOARD UPDATES ----
  function getLocalPlayer() {
    return players.find(function (p) { return p.isLocal; }) || players[0];
  }

  function pushKillFeed(killer, victim, weapon) {
    killFeed.unshift({ killer: killer, victim: victim, weapon: weapon, time: Date.now() });
    if (killFeed.length > 4) killFeed.pop();
    const box = document.getElementById('hud-kill-feed');
    if (box) {
      box.innerHTML = killFeed
        .map(function (k) {
          return '<div class="kill-item"><span class="k-killer">' + k.killer +
            '</span> <span class="k-wep">[' + k.weapon + ']</span> <span class="k-victim">' +
            k.victim + '</span></div>';
        })
        .join('');
    }
  }

  function updateHudDom() {
    const p = getLocalPlayer();
    if (!p) return;
    const wep = window.StrikeArsenal.getWeapon(p.weaponId);
    const slot = p.activeSlotIndex;

    const hpBar = document.getElementById('hud-hp-fill');
    const shBar = document.getElementById('hud-shield-fill');
    const fuelBar = document.getElementById('hud-fuel-fill');
    const wepName = document.getElementById('hud-weapon-name');
    const ammoTxt = document.getElementById('hud-ammo-text');
    const grenTxt = document.getElementById('hud-grenade-count');
    const timerTxt = document.getElementById('hud-match-timer');
    const scoreTxt = document.getElementById('hud-score-summary');

    const scopeLabelEl = document.getElementById('hud-scope-label');
    const scopeBtnEl = document.getElementById('hud-scope-btn');
    const equipBtnEl = document.getElementById('hud-equip-btn');
    const equipLabelEl = document.getElementById('hud-equip-label');
    const sc = window.StrikeArsenal.getWeaponScope ? window.StrikeArsenal.getWeaponScope(wep) : null;

    if (hpBar) hpBar.style.width = Math.max(0, p.hp) + '%';
    if (shBar) shBar.style.width = Math.max(0, p.shield) + '%';
    if (fuelBar) fuelBar.style.width = Math.max(0, Math.round(p.fuel)) + '%';
    if (wepName) wepName.textContent = wep.name;
    if (ammoTxt) {
      ammoTxt.textContent = wep.isMelee
        ? '∞ MELEE'
        : p.reloadTimerMs > 0
          ? 'RELOADING...'
          : (p.magAmmo[slot] + ' / ' + p.reserveAmmo[slot]);
    }
    if (grenTxt) grenTxt.textContent = String(p.grenadeCount);
    if (scopeLabelEl && sc) {
      scopeLabelEl.textContent = sc.zoomLevel ? (sc.zoomLevel.toFixed(1) + 'x') : 'SCOPE';
    }
    if (scopeBtnEl) {
      scopeBtnEl.classList.toggle('scope-active', scopeZoomActive);
      scopeBtnEl.classList.toggle('active-toggle', scopeZoomActive);
    }
    if (equipBtnEl) {
      if (nearbyLootItem && nearbyLootItem.kind === 'WEAPON' && p.hp > 0) {
        const lootWep = window.StrikeArsenal.getWeapon(nearbyLootItem.weaponId);
        equipBtnEl.style.display = 'inline-flex';
        if (equipLabelEl) equipLabelEl.textContent = 'EQUIP ' + lootWep.name;
      } else {
        equipBtnEl.style.display = 'none';
      }
    }
    if (timerTxt) {
      const m = Math.floor(timeRemainingSec / 60);
      const s = Math.floor(timeRemainingSec % 60);
      timerTxt.textContent = m + ':' + (s < 10 ? '0' : '') + s;
    }
    if (scoreTxt) {
      scoreTxt.textContent = 'K: ' + p.kills + ' | D: ' + p.deaths + ' | ' + players.length + '/6 P';
    }
    const rankBadgeEl = document.getElementById('hud-player-rank-badge');
    if (rankBadgeEl && window.StrikeArsenal && window.StrikeArsenal.getPlayerRank) {
      const r = window.StrikeArsenal.getPlayerRank(careerXp + (p.kills || 0) * 10);
      rankBadgeEl.textContent = 'Lv' + r.current.level + ' ' + r.current.title;
      rankBadgeEl.style.color = r.current.color;
    }
  }

  function finishMatch(reason) {
    if (window.StrikeAudio && window.StrikeAudio.stopAllLoops) window.StrikeAudio.stopAllLoops();
    isRunning = false;
    const sorted = players.slice().sort(function (a, b) {
      return (b.kills - a.kills) || (a.deaths - b.deaths);
    });
    const winner = sorted[0];
    const localP = getLocalPlayer();
    const runnerUp = sorted[1];
    // A tie at the top (e.g. everyone on 0 kills) is NOT a victory
    const isVictory = !!(winner && localP && winner.id === localP.id && (localP.kills || 0) > 0 &&
      (!runnerUp || localP.kills > runnerUp.kills || (localP.kills === runnerUp.kills && localP.deaths < runnerUp.deaths)));

    let xpGained = 0;
    let rankUpTitle = null;
    if (localP) {
      const placement = sorted.findIndex(function (q) { return q.id === localP.id; }) + 1 || sorted.length;
      const before = window.StrikeArsenal.getPlayerRank(careerXp).current.level;
      xpGained = computeMatchXp(localP, placement, isVictory);
      careerXp += xpGained;
      totalCareerKills += Math.max(0, localP.kills || 0);
      try { localStorage.setItem('strike_arena_total_kills', String(totalCareerKills)); } catch (_) {}
      saveCareerXp();
      const afterR = window.StrikeArsenal.getPlayerRank(careerXp);
      if (afterR.current.level > before) rankUpTitle = afterR.current.title;
      localP.rankLevel = afterR.current.level;
      updateRankUi();
      pushRankToApp();
    }

    window.StrikeAudio.play(isVictory ? 'victory_fanfare' : 'defeat_cue', 'sfx');

    // Notify Android bridge for tournament/wallet settlement
    if (window.AndroidStrike && window.AndroidStrike.onMatchFinished) {
      window.AndroidStrike.onMatchFinished(
        matchConfig.mode,
        isVictory,
        localP ? localP.kills : 0,
        localP ? localP.score : 0
      );
    }

    const titleEl = document.getElementById('results-title');
    const tbody = document.getElementById('results-scoreboard-rows');
    if (titleEl) {
      titleEl.textContent = isVictory ? '🏆 VICTORY — MVP COMMANDO!' : '⚔️ MATCH COMPLETE (' + reason + ')';
      titleEl.style.color = isVictory ? '#34D399' : '#38BDF8';
    }
    if (tbody) {
      tbody.innerHTML = sorted
        .map(function (pl, idx) {
          return '<tr class="' + (pl.isLocal ? 'row-local' : '') + '">' +
            '<td>#' + (idx + 1) + '</td>' +
            '<td>' + pl.name + (pl.isLocal ? ' (YOU)' : '') + '</td>' +
            '<td>' + pl.kills + '</td>' +
            '<td>' + pl.deaths + '</td>' +
            '<td>' + pl.score + '</td>' +
            '</tr>';
        })
        .join('');
    }
    // XP & rank-up summary
    let xpEl = document.getElementById('results-xp-summary');
    if (!xpEl && titleEl && titleEl.parentNode) {
      xpEl = document.createElement('div');
      xpEl.id = 'results-xp-summary';
      xpEl.className = 'results-xp-summary';
      titleEl.parentNode.insertBefore(xpEl, titleEl.nextSibling);
    }
    if (xpEl) {
      const rr = window.StrikeArsenal.getPlayerRank(careerXp);
      xpEl.innerHTML =
        '<canvas id="results-rank-insignia" width="44" height="44"></canvas>' +
        '<div class="rx-body"><div class="rx-title" style="color:' + rr.current.color + ';">' +
        (rankUpTitle ? '⬆ PROMOTED: ' : '') + rr.current.title + ' · Lv ' + rr.current.level + '</div>' +
        '<div class="rx-bar"><i style="width:' + rr.progressPct + '%"></i></div>' +
        '<div class="rx-sub">+' + xpGained + ' XP · ' + careerXp + (rr.next ? ' / ' + rr.next.minXp : '') + ' XP' +
        (rr.next ? ' · next: ' + rr.next.title : ' · MAX RANK') + '</div></div>';
      const ic = document.getElementById('results-rank-insignia');
      if (ic && window.StrikeCharacterRenderer.drawRankInsignia) {
        const c2 = ic.getContext('2d');
        c2.clearRect(0, 0, 44, 44);
        window.StrikeCharacterRenderer.drawRankInsignia(c2, rr.current.level, 22, 21, 36);
      }
      xpEl.classList.toggle('rank-up', !!rankUpTitle);
    }
    document.getElementById('results-modal').style.display = 'flex';
  }

  // ---- TOUCH CONTROLS (Dual Virtual Joysticks + Action Buttons) ----
  function bindTouchControls() {
    bindVirtualJoystick('hud-move-stick', 'hud-move-knob', function (nx, ny, active) {
      if (window.StrikeHudEditor.isEditing()) return;
      input.moveX = active ? nx : 0;
      input.moveY = active ? ny : 0;
    });

    bindVirtualJoystick('hud-aim-stick', 'hud-aim-knob', function (nx, ny, active) {
      if (window.StrikeHudEditor.isEditing()) return;
      const mag = Math.hypot(nx, ny);
      if (active && mag > 0.15) {
        input.aimX = nx;
        input.aimY = ny;
        input.aimActive = true;
        // Outer ring auto-fires just like Mini Militia dual-stick shooter
        input.firing = mag > 0.52;
      } else {
        input.aimActive = false;
        input.firing = false;
      }
    });

    const jetBtn = document.getElementById('hud-jetpack-btn');
    if (jetBtn) {
      jetBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        try { jetBtn.setPointerCapture(e.pointerId); } catch (_) {}
        input.jetpack = true;
      });
      const stopJet = function () { input.jetpack = false; };
      jetBtn.addEventListener('pointerup', stopJet);
      jetBtn.addEventListener('pointercancel', stopJet);
      jetBtn.addEventListener('lostpointercapture', stopJet);
    }

    const jumpBtn = document.getElementById('hud-jump-btn');
    if (jumpBtn) {
      jumpBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        input.jumpPressed = true;
      });
    }

    const grenBtn = document.getElementById('hud-grenade-btn');
    if (grenBtn) {
      grenBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        throwGrenade(getLocalPlayer());
      });
    }

    const reloadBtn = document.getElementById('hud-reload-btn');
    if (reloadBtn) {
      reloadBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        startReload(getLocalPlayer());
      });
    }

    const swapBtn = document.getElementById('hud-swap-btn');
    if (swapBtn) {
      swapBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        swapWeaponSlot(getLocalPlayer());
      });
    }

    const meleeBtn = document.getElementById('hud-melee-btn');
    if (meleeBtn) {
      meleeBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        triggerMeleeAttack(getLocalPlayer());
      });
    }

    const scopeBtn = document.getElementById('hud-scope-btn');
    if (scopeBtn) {
      scopeBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        scopeZoomActive = !scopeZoomActive;
        scopeBtn.classList.toggle('active-toggle', scopeZoomActive);
        scopeBtn.classList.toggle('scope-active', scopeZoomActive);
        window.StrikeAudio.play('ui_click', 'sfx');
      });
    }

    const equipBtn = document.getElementById('hud-equip-btn');
    if (equipBtn) {
      equipBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        equipNearbyLoot();
      });
    }

    const pttBtn = document.getElementById('hud-voice-ptt-btn');
    if (pttBtn) {
      pttBtn.addEventListener('pointerdown', function (e) {
        if (window.StrikeHudEditor.isEditing()) return;
        e.preventDefault();
        try { pttBtn.setPointerCapture(e.pointerId); } catch (_) {}
        pttBtn.classList.add('ptt-live');
        window.StrikeNetVoice.setPttPressed(true);
      });
      const releasePtt = function () {
        pttBtn.classList.remove('ptt-live');
        window.StrikeNetVoice.setPttPressed(false);
      };
      pttBtn.addEventListener('pointerup', releasePtt);
      pttBtn.addEventListener('pointercancel', releasePtt);
      pttBtn.addEventListener('lostpointercapture', releasePtt);
    }
  }

  function bindVirtualJoystick(zoneId, knobId, onMove) {
    const zone = document.getElementById(zoneId);
    const knob = document.getElementById(knobId);
    if (!zone || !knob) return;
    let activePointerId = null;

    zone.addEventListener('pointerdown', function (e) {
      if (window.StrikeHudEditor.isEditing()) return;
      e.preventDefault();
      activePointerId = e.pointerId;
      zone.setPointerCapture(e.pointerId);
      handlePointer(e);
    });

    zone.addEventListener('pointermove', function (e) {
      if (e.pointerId !== activePointerId || window.StrikeHudEditor.isEditing()) return;
      e.preventDefault();
      handlePointer(e);
    });

    const resetStick = function (e) {
      if (e.pointerId !== activePointerId) return;
      activePointerId = null;
      knob.style.transform = 'translate(-50%, -50%)';
      onMove(0, 0, false);
    };
    zone.addEventListener('pointerup', resetStick);
    zone.addEventListener('pointercancel', resetStick);
    zone.addEventListener('lostpointercapture', resetStick);

    function handlePointer(e) {
      const rect = zone.getBoundingClientRect();
      const cx = rect.left + rect.width / 2;
      const cy = rect.top + rect.height / 2;
      const maxR = rect.width * 0.42;
      let dx = e.clientX - cx;
      let dy = e.clientY - cy;
      const dist = Math.hypot(dx, dy);
      if (dist > maxR) {
        dx = (dx / dist) * maxR;
        dy = (dy / dist) * maxR;
      }
      knob.style.transform = 'translate(calc(-50% + ' + dx + 'px), calc(-50% + ' + dy + 'px))';
      onMove(dx / maxR, dy / maxR, true);
    }
  }

  function bindKeyboardFallback() {
    const keys = {};
    window.addEventListener('keydown', function (e) {
      keys[e.code] = true;
      syncKeys();
      if (e.code === 'KeyR') startReload(getLocalPlayer());
      if (e.code === 'KeyG') throwGrenade(getLocalPlayer());
      if (e.code === 'KeyQ') swapWeaponSlot(getLocalPlayer());
      if (e.code === 'KeyE') equipNearbyLoot();
      if (e.code === 'KeyF' || e.code === 'ShiftLeft') {
        scopeZoomActive = !scopeZoomActive;
        updateHudDom();
      }
    });
    window.addEventListener('keyup', function (e) {
      keys[e.code] = false;
      syncKeys();
    });
    function syncKeys() {
      input.moveX = (keys['KeyD'] || keys['ArrowRight'] ? 1 : 0) - (keys['KeyA'] || keys['ArrowLeft'] ? 1 : 0);
      input.jetpack = !!(keys['KeyW'] || keys['Space']);
    }
  }

  // ---- CHARACTER CUSTOMIZATION STUDIO & ARSENAL SELECTOR UI ----
  function populateUiMenus() {
    // 1. Maps selector
    const mapSelect = document.getElementById('lobby-map-select');
    if (mapSelect) {
      mapSelect.innerHTML = window.StrikeMaps.getAllMaps()
        .map(function (m) {
          return '<option value="' + m.id + '">' + m.name + '</option>';
        })
        .join('');
      mapSelect.addEventListener('change', function () {
        matchConfig.mapId = mapSelect.value;
      });
    }

    // 2. Primary & Secondary Weapon selectors
    const allWeps = window.StrikeArsenal.getAllWeaponsList();
    const priSel = document.getElementById('loadout-primary-select');
    const secSel = document.getElementById('loadout-secondary-select');
    const grenSel = document.getElementById('loadout-grenade-select');

    if (priSel) {
      priSel.innerHTML = allWeps
        .filter(function (w) { return !w.isMelee; })
        .map(function (w) {
          return '<option value="' + w.id + '"' + (w.id === localLoadout.primaryWeapon ? ' selected' : '') + '>' +
            '[' + w.category + '] ' + w.name + ' (DMG ' + w.damage + ')</option>';
        })
        .join('');
      priSel.addEventListener('change', function () {
        localLoadout.primaryWeapon = priSel.value;
        saveLoadout();
      });
    }

    if (secSel) {
      secSel.innerHTML = allWeps
        .filter(function (w) { return !w.isMelee; })
        .map(function (w) {
          return '<option value="' + w.id + '"' + (w.id === localLoadout.secondaryWeapon ? ' selected' : '') + '>' +
            '[' + w.category + '] ' + w.name + '</option>';
        })
        .join('');
      secSel.addEventListener('change', function () {
        localLoadout.secondaryWeapon = secSel.value;
        saveLoadout();
      });
    }

    if (grenSel) {
      grenSel.innerHTML = Object.values(window.StrikeArsenal.GRENADES)
        .map(function (g) {
          return '<option value="' + g.id + '"' + (g.id === localLoadout.grenadeType ? ' selected' : '') + '>' +
            g.name + ' (DMG ' + g.damage + ')</option>';
        })
        .join('');
      grenSel.addEventListener('change', function () {
        localLoadout.grenadeType = grenSel.value;
        saveLoadout();
      });
    }

    // 3. 15 Character Appearance Customization Dropdowns
    const custContainer = document.getElementById('customizer-slots-grid');
    if (custContainer) {
      const slotLabels = {
        faceType: '😊 Expression (Hasi/Rag)',
        beardStyle: '🧔 Beard (Dari)',
        mustacheStyle: '🥸 Mustache (Gof)',
        hairStyle: '💇 Hair Style (Chul)',
        hairColor: '🎨 Hair Color',
        skinTone: 'Skin Tone',
        helmetType: 'Helmet / Hat',
        headAccessory: 'Head Gear',
        glassesStyle: 'Visor / Goggles',
        outfitColor: 'Uniform Camo',
        vestArmor: 'Tactical Vest',
        glovesStyle: 'Combat Gloves',
        shoesBoots: 'Combat Boots',
        backpackJet: 'Jetpack Thruster',
        beltGear: 'Utility Belt',
        shoulderAccessory: 'Shoulder Gear',
        badgeEmblem: 'Squad Emblem'
      };
      custContainer.innerHTML = Object.keys(slotLabels)
        .map(function (slotKey) {
          const opts = window.StrikeArsenal.CUSTOMIZATION_OPTIONS[slotKey] || [];
          const currentVal = localLoadout.appearance[slotKey];
          return '<div class="cust-field">' +
            '<label>' + slotLabels[slotKey] + '</label>' +
            '<select data-cust-slot="' + slotKey + '">' +
            opts.map(function (o) {
              return '<option value="' + o.id + '"' + (o.id === currentVal ? ' selected' : '') + '>' + o.label + '</option>';
            }).join('') +
            '</select></div>';
        })
        .join('');

      custContainer.querySelectorAll('select[data-cust-slot]').forEach(function (sel) {
        sel.addEventListener('change', function () {
          const key = sel.getAttribute('data-cust-slot');
          localLoadout.appearance[key] = sel.value;
          window.StrikeAudio.play('ui_click', 'sfx');
          syncMiniMilitiaStepperLabels();
          saveLoadout();
        });
      });
    }
  }

  function updateRankUi() {
    if (!window.StrikeArsenal || !window.StrikeArsenal.getPlayerRank) return;
    const r = window.StrikeArsenal.getPlayerRank(careerXp);
    const badgeEl = document.getElementById('lobby-rank-badge');
    const titleEl = document.getElementById('lobby-rank-title');
    const killsEl = document.getElementById('lobby-rank-kills');
    const progEl = document.getElementById('lobby-rank-progress');
    if (badgeEl && badgeEl.getContext && window.StrikeCharacterRenderer && window.StrikeCharacterRenderer.drawRankInsignia) {
      const c2 = badgeEl.getContext('2d');
      c2.clearRect(0, 0, badgeEl.width, badgeEl.height);
      window.StrikeCharacterRenderer.drawRankInsignia(c2, r.current.level, badgeEl.width / 2, badgeEl.height / 2 - 1, badgeEl.width * 0.82);
    } else if (badgeEl) {
      badgeEl.textContent = r.current.badge;
    }
    if (titleEl) {
      titleEl.textContent = r.current.title + ' (Lv ' + r.current.level + ')';
      titleEl.style.color = r.current.color;
    }
    if (killsEl) {
      killsEl.textContent = r.next ? (careerXp + '/' + r.next.minXp + ' XP') : (careerXp + ' XP (MAX)');
    }
    if (progEl) {
      progEl.style.width = r.progressPct + '%';
    }
    const nameEl = document.getElementById('lobby-player-name-label');
    if (nameEl) {
      nameEl.innerHTML = '<span style="color:' + r.current.color + ';">Lv' + r.current.level + '</span> ' + localPlayerName;
    }
    const lp = getLocalPlayer && getLocalPlayer();
    if (lp) lp.rankLevel = r.current.level;
  }

  function syncPlayerNameUi() {
    updateRankUi();
    const badgeEl = document.getElementById('lobby-name-card-badge');
    if (badgeEl) {
      badgeEl.textContent = localNameChangeCards > 0 ? ('Card x' + localNameChangeCards) : 'Buy Card';
      badgeEl.style.background = localNameChangeCards > 0 ? '#10B981' : '#F59E0B';
    }
    const localP = getLocalPlayer();
    if (localP) localP.name = localPlayerName;
  }

  function syncMiniMilitiaStepperLabels() {
    const keys = ['faceType', 'beardStyle', 'mustacheStyle', 'hairStyle', 'hairColor', 'helmetType', 'outfitColor', 'vestArmor', 'backpackJet'];
    keys.forEach(function (slotKey) {
      const el = document.getElementById('mm-label-' + slotKey);
      const opts = window.StrikeArsenal.CUSTOMIZATION_OPTIONS[slotKey] || [];
      const curId = localLoadout.appearance[slotKey];
      const found = opts.find(function (o) { return o.id === curId; }) || opts[0];
      if (el && found) {
        el.textContent = found.label.replace(/\s*\(.*?\)/, '');
      }
      const sel = document.querySelector('select[data-cust-slot="' + slotKey + '"]');
      if (sel && found) {
        sel.value = found.id;
      }
    });
  }

  function cycleAppearanceSlot(slotKey, delta) {
    const opts = window.StrikeArsenal.CUSTOMIZATION_OPTIONS[slotKey] || [];
    if (!opts.length) return;
    const curId = localLoadout.appearance[slotKey];
    let idx = opts.findIndex(function (o) { return o.id === curId; });
    if (idx < 0) idx = 0;
    idx = (idx + delta + opts.length) % opts.length;
    localLoadout.appearance[slotKey] = opts[idx].id;
    window.StrikeAudio.play('ui_click', 'sfx');
    syncMiniMilitiaStepperLabels();
    saveLoadout();
  }

  function randomizeAppearance() {
    Object.keys(window.StrikeArsenal.CUSTOMIZATION_OPTIONS).forEach(function (slotKey) {
      const opts = window.StrikeArsenal.CUSTOMIZATION_OPTIONS[slotKey] || [];
      if (opts.length > 0) {
        const pick = opts[Math.floor(Math.random() * opts.length)];
        localLoadout.appearance[slotKey] = pick.id;
      }
    });
    window.StrikeAudio.play('ui_click', 'sfx');
    syncMiniMilitiaStepperLabels();
    saveLoadout();
  }

  function requestNameChange() {
    window.StrikeAudio.play('ui_click', 'sfx');
    if (window.AndroidStrike && window.AndroidStrike.requestNameChange) {
      window.AndroidStrike.requestNameChange();
    } else {
      alert('Name Change Card required! Visit the Game Shop (Armory) to purchase a Name Change Card.');
    }
  }

  function setPlayerNameFromHost(newName, cardCount) {
    if (newName && String(newName).trim()) {
      localPlayerName = String(newName).trim();
      try {
        localStorage.setItem('fynplay_custom_player_name', localPlayerName);
      } catch (_) {}
    }
    if (typeof cardCount === 'number') {
      localNameChangeCards = cardCount;
    }
    syncPlayerNameUi();
  }

  function renderCustomizationPreview() {
    if (!previewCtx || !previewCanvas) return;
    const w = previewCanvas.width;
    const h = previewCanvas.height;
    previewCtx.clearRect(0, 0, w, h);

    // Subtle tactical grid
    previewCtx.fillStyle = '#0F172A';
    previewCtx.fillRect(0, 0, w, h);

    const previewSoldier = {
      x: w / 2,
      y: h / 2 + 28,
      aimAngle: -0.15,
      hp: 100,
      shield: 50,
      jetpacking: true,
      animState: 'JETPACK_HOVER',
      weaponId: localLoadout.primaryWeapon || 'ar_strike',
      appearance: localLoadout.appearance
    };
    window.StrikeCharacterRenderer.drawSoldier(previewCtx, previewSoldier, elapsedSec, true);
  }

  function handleVoiceUiUpdate(vState) {
    const micBtn = document.getElementById('hud-voice-mic-btn');
    const spkBtn = document.getElementById('hud-voice-spk-btn');
    const badge = document.getElementById('hud-voice-status-text');
    if (micBtn) {
      micBtn.textContent = vState.isJoined && !vState.isMicMuted ? '🎙️ MIC ON' : '🔇 MIC OFF';
      micBtn.classList.toggle('voice-on', vState.isJoined && !vState.isMicMuted);
    }
    if (spkBtn) {
      spkBtn.textContent = vState.isSpeakerMuted ? '🔈 SPK OFF' : '🔊 SPK ON';
    }
    if (badge) {
      const mins = Math.floor((vState.remainingSec || 0) / 60);
      badge.textContent = (vState.isJoined ? ('LIVE ' + vState.scope) : 'VOICE READY') + ' • ' + mins + 'm';
    }
  }

  return {
    init,
    startMatch,
    equipNearbyLoot,
    cycleAppearanceSlot,
    randomizeAppearance,
    requestNameChange,
    setPlayerNameFromHost,
    pauseMatch: function (p) {
      isPaused = !!p;
      if (isPaused) {
        resetTransientInputs();
        if (window.StrikeAudio && window.StrikeAudio.stopAllLoops) window.StrikeAudio.stopAllLoops();
      } else {
        lastFrameMs = 0;
        physicsAccumulator = 0;
      }
      document.getElementById('pause-modal').style.display = isPaused ? 'flex' : 'none';
    },
    returnToLobby: function () {
      if (window.StrikeAudio && window.StrikeAudio.stopAllLoops) window.StrikeAudio.stopAllLoops();
      isRunning = false;
      isPaused = false;
      lastFrameMs = 0;
      physicsAccumulator = 0;
      resetTransientInputs();
      scopeZoomActive = false;
      updateRankUi();
      document.getElementById('combat-hud-layer').style.display = 'none';
      document.getElementById('pause-modal').style.display = 'none';
      document.getElementById('results-modal').style.display = 'none';
      document.getElementById('lobby-screen').style.display = 'flex';
    },
    setModeAndStart: function (mode) {
      startMatch({ mode: mode });
    },
    getMatchConfig: function () {
      return matchConfig;
    },
    getTotalKills: function () {
      return totalCareerKills;
    },
    getCareerXp: function () {
      return careerXp;
    },
    updateRankUi
  };
})();
