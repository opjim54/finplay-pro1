/**
 * Apex Fury 3D — Realistic Highway Combat Racing Engine (Three.js + Blender GLB Fleet)
 * Features:
 * - 13 Blender-modified Combat Cars, 4x4 Pickups, Armored Dozer, Semi-Trucks & Koenigsegg Hypercar
 * - Hydraulic deployable Roof Gun Turrets & Side/Bed 4-Tube Rocket Launchers on every vehicle
 * - Interactive 3D Pit Garage Dealership & Live Weapon Mod Preview Turntable
 * - Rebuilt Realistic Multi-Layer Sunset Coastal/Metropolis Highway Map with Terrain, Guardrails, Gantries & Reflections
 * - Momentum-based Mass-Weighted Car Crash Physics, Suspension Springs, Centrifugal Cornering, Skidmarks & Debris
 */
window.CarRacingEngine = (function () {
  'use strict';

  const CAM_MODES = ['CHASE', 'HOOD', 'COCKPIT', 'DRONE'];

  const BODY_SPECS = {
    car_body_interceptor:   { name: 'Interceptor GT',        cls: 'SPORT COUPE', price: 0,  maxKmh: 288, accel: 45, armor: 1.06, handling: 1.14, mass: 1520, halfW: 1.00, halfL: 2.36, color: 0x0ea5e9, icon: '🏎️' },
    car_body_blaze_orange:  { name: 'Blaze Orange GT',       cls: 'FASTBACK',    price: 10, maxKmh: 295, accel: 47, armor: 1.05, handling: 1.18, mass: 1460, halfW: 0.96, halfL: 2.49, color: 0xf97316, icon: '🧡' },
    car_body_viper_green:   { name: 'Viper Strike RS',       cls: 'GT COUPE',    price: 15, maxKmh: 302, accel: 48, armor: 1.08, handling: 1.24, mass: 1480, halfW: 0.96, halfL: 2.49, color: 0x10b981, icon: '💚' },
    car_body_shadow_gt:     { name: 'Shadow Stealth Muscle', cls: 'MUSCLE',      price: 20, maxKmh: 306, accel: 50, armor: 1.15, handling: 1.15, mass: 1640, halfW: 0.92, halfL: 2.41, color: 0x475569, icon: '🖤' },
    car_body_trailblazer:   { name: 'Trailblazer 4x4',       cls: '4X4 PICKUP',  price: 25, maxKmh: 286, accel: 44, armor: 1.28, handling: 1.06, mass: 2450, halfW: 1.10, halfL: 2.58, color: 0x94a3b8, icon: '🛻' },
    car_body_raptor_4x4:    { name: 'Raptor Red 4x4',        cls: 'MONSTER 4X4', price: 30, maxKmh: 292, accel: 46, armor: 1.38, handling: 1.06, mass: 2750, halfW: 1.15, halfL: 2.50, color: 0xef4444, icon: '🚙' },
    car_body_titan_armor:   { name: 'Titan Tactical SUV',    cls: 'ARMORED SUV', price: 40, maxKmh: 298, accel: 46, armor: 1.55, handling: 1.06, mass: 3100, halfW: 1.15, halfL: 2.50, color: 0x8b5cf6, icon: '🛡️' },
    car_body_dozer_titan:   { name: 'Iron Dozer Heavy',      cls: 'BULLDOZER',   price: 45, maxKmh: 274, accel: 42, armor: 2.05, handling: 0.95, mass: 5800, halfW: 1.18, halfL: 2.50, color: 0xeab308, icon: '🚜' },
    car_body_war_hauler:    { name: 'War Hauler Flatbed',    cls: 'COMBAT TRUCK',price: 55, maxKmh: 280, accel: 41, armor: 1.85, handling: 0.95, mass: 6800, halfW: 1.28, halfL: 4.72, color: 0xd97706, icon: '🚚' },
    car_body_timber_rig:    { name: 'Goliath Cargo Rig',     cls: 'HEAVY TRUCK', price: 60, maxKmh: 282, accel: 41, armor: 1.92, handling: 0.94, mass: 7200, halfW: 1.28, halfL: 4.70, color: 0x3b82f6, icon: '🚛' },
    car_body_crimson_semi:  { name: 'Crimson 18-Wheeler',    cls: 'SEMI-TRUCK',  price: 70, maxKmh: 288, accel: 43, armor: 2.15, handling: 0.92, mass: 8200, halfW: 1.20, halfL: 5.31, color: 0xdc2626, icon: '🚒' },
    car_body_obsidian_semi: { name: 'Obsidian Stealth Semi', cls: 'SEMI-TRUCK',  price: 75, maxKmh: 292, accel: 44, armor: 2.22, handling: 0.93, mass: 8400, halfW: 1.28, halfL: 4.72, color: 0x1e293b, icon: '🏴' },
    car_body_apex_gt:       { name: 'Koenigsegg Apex',       cls: 'HYPERCAR',    price: 85, maxKmh: 338, accel: 55, armor: 1.22, handling: 1.32, mass: 1380, halfW: 1.17, halfL: 2.38, color: 0xea580c, icon: '⚡' }
  };

  const GUN_SPECS = {
    NONE:            { id: 'car_gun_none',   name: 'Standard Tactical MG', price: 0,  cooldown: 0.22, damage: 8,  color: 0xfbbf24, icon: '🔫', desc: 'Built-in retractable roof autocannon' },
    car_gun_none:    { id: 'car_gun_none',   name: 'Standard Tactical MG', price: 0,  cooldown: 0.22, damage: 8,  color: 0xfbbf24, icon: '🔫', desc: 'Built-in retractable roof autocannon' },
    car_gun_vulcan:  { id: 'car_gun_vulcan', name: 'Twin Vulcan MG',       price: 40, cooldown: 0.11, damage: 12, color: 0xfbbf24, icon: '🔫', desc: 'Rapid-fire dual rotary barrels (2x rate)' },
    car_gun_plasma:  { id: 'car_gun_plasma', name: 'Plasma Railcannon',    price: 85, cooldown: 0.15, damage: 20, color: 0x38bdf8, icon: '☄️', desc: 'Armor-piercing plasma bolts + speed shock' }
  };

  const LAUNCHER_SPECS = {
    NONE:                  { id: 'car_launcher_none',     name: 'Standard Rocket Pod', price: 0,   cooldown: 3.0, damage: 24, burst: 1, icon: '🚀', desc: 'Built-in deployable side missile pod' },
    car_launcher_none:     { id: 'car_launcher_none',     name: 'Standard Rocket Pod', price: 0,   cooldown: 3.0, damage: 24, burst: 1, icon: '🚀', desc: 'Built-in deployable side missile pod' },
    car_launcher_viper:    { id: 'car_launcher_viper',    name: 'Viper Rocket',        price: 60,  cooldown: 2.0, damage: 36, burst: 1, icon: '🚀', desc: 'High-explosive warhead + faster reload' },
    car_launcher_hellfire: { id: 'car_launcher_hellfire', name: 'Hellfire Quad Pod',   price: 110, cooldown: 2.3, damage: 30, burst: 2, icon: '💥', desc: 'Twin simultaneous missile salvo + splash' }
  };

  function isNoGun(gunId) {
    return !gunId || gunId === 'NONE' || gunId === 'car_gun_none';
  }

  function isNoLauncher(launcherId) {
    return !launcherId || launcherId === 'NONE' || launcherId === 'car_launcher_none';
  }

  let scene, camera, renderer;
  let clock = null;
  let animationFrameId = null;

  let config = {
    playerId: 'local_1',
    playerName: 'Racer',
    nameChangeCards: 0,
    roomCode: 'APEX6P',
    mode: 'AI', // 'AI' | 'ONLINE' | 'BLUETOOTH' | 'TOURNAMENT'
    botAccuracy: 55,
    soundOn: true,
    carBodyId: 'car_body_interceptor',
    carGunId: 'car_gun_none',
    carLauncherId: 'car_launcher_none',
    carHpPercent: 100,
    gameCoins: 200,
    ownedArmoryCsv: 'car_body_interceptor'
  };

  // Standalone fallback wallet persistence (when opened outside Android WebView)
  let localOwnedSet = new Set(['car_body_interceptor']);
  let garageTab = 'CARS'; // 'CARS' | 'GUNS' | 'LAUNCHERS'
  let garagePreviewBodyId = 'car_body_interceptor';
  let garagePreviewRig = null;
  let garageStageGroup = null;
  let garagePreviewState = {
    gunOpen: false,
    launcherOpen: false,
    gunDeploy: 0,
    launcherDeploy: 0,
    spinAngle: 0
  };

  // GLB Loader & Template Cache
  let gltfLoader = null;
  const vehicleTemplateCache = {};
  const vehicleLoadPromises = {};

  let trackDistanceMeters = 2000;
  let camIndex = 0;
  let phase = 'LOBBY'; // 'LOBBY' | 'COUNTDOWN' | 'RACING' | 'FINISHED'
  let countdownTimer = 0;
  let lastCountdownInt = 4;

  const ROAD_HALF_WIDTH = 13.5;
  const SEG_LEN = 12;
  const VISIBLE_SEGMENTS = 30;

  let roadSegments = [];
  let finishArchGroup = null;
  let horizonSunGroup = null;
  let racers = [];
  let obstacles = [];
  let projectiles = [];
  let explosions = [];
  let nitroParticles = [];
  let smokeParticles = [];
  let debrisPieces = [];
  let skidmarks = [];
  let skidCursor = 0;
  let effectPools = null;
  let cameraShake = 0;
  let driftCamRoll = 0;
  let driftCamLatOffset = 0;
  let driftCamYawLead = 0;
  let camTargetVec = null;
  const COOLDOWN_RING_CIRCUMFERENCE = 2 * Math.PI * 29;
  const weaponCooldownUiState = {
    gunWasCooling: false,
    launcherWasCooling: false
  };
  let lastNetworkSyncTime = 0;
  let lastHpReportTime = 0;
  let lastMinimapRenderTime = 0;
  let eventToastTimeout = null;
  const domCache = {};
  const textCache = {};
  let cachedMinimapCanvas = null;
  let cachedMinimapCtx = null;

  const input = {
    left: false,
    right: false,
    brake: false,
    nitro: false,
    fireGun: false,
    fireRocket: false
  };

  // --- Deterministic Winding Highway Geometry Functions ---
  function roadCenterX(distMeters) {
    return (
      Math.sin(distMeters * 0.0042) * 34 +
      Math.sin(distMeters * 0.0115) * 14
    );
  }

  function roadSlopeDerivX(distMeters) {
    return (
      Math.cos(distMeters * 0.0042) * 34 * 0.0042 +
      Math.cos(distMeters * 0.0115) * 14 * 0.0115
    );
  }

  function roadCurvatureX(distMeters) {
    return (
      -Math.sin(distMeters * 0.0042) * 34 * 0.0042 * 0.0042 -
      Math.sin(distMeters * 0.0115) * 14 * 0.0115 * 0.0115
    );
  }

  function roadElevationY(distMeters) {
    return (
      Math.sin(distMeters * 0.0055) * 4.2 +
      Math.cos(distMeters * 0.012) * 1.4
    );
  }

  function roadSlopeDerivY(distMeters) {
    return (
      Math.cos(distMeters * 0.0055) * 4.2 * 0.0055 -
      Math.sin(distMeters * 0.012) * 1.4 * 0.012
    );
  }

  let sharedMats = {};
  let sharedGeos = {};

  function createSunsetSkyTexture() {
    const c = document.createElement('canvas');
    c.width = 64;
    c.height = 256;
    const ctx = c.getContext('2d');
    const g = ctx.createLinearGradient(0, 0, 0, 256);
    g.addColorStop(0.0, '#070a1c');
    g.addColorStop(0.26, '#172554');
    g.addColorStop(0.50, '#4c1d95');
    g.addColorStop(0.72, '#db2777');
    g.addColorStop(0.88, '#f97316');
    g.addColorStop(1.0, '#fde047');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, 64, 256);
    ctx.fillStyle = 'rgba(255,255,255,0.68)';
    for (let i = 0; i < 28; i++) {
      ctx.fillRect((i * 19) % 62, (i * 11) % 74, 1.3, 1.3);
    }
    const tex = new THREE.CanvasTexture(c);
    tex.minFilter = THREE.LinearFilter;
    return tex;
  }

  function createEnvReflectionTexture(rendererRef) {
    if (!THREE.PMREMGenerator) return null;
    try {
      const c = document.createElement('canvas');
      c.width = 256;
      c.height = 128;
      const ctx = c.getContext('2d');
      const g = ctx.createLinearGradient(0, 0, 0, 128);
      g.addColorStop(0.0, '#1e3a8a');
      g.addColorStop(0.35, '#9333ea');
      g.addColorStop(0.50, '#fb923c');
      g.addColorStop(0.55, '#fde047');
      g.addColorStop(0.58, '#1e293b');
      g.addColorStop(1.0, '#090d16');
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, 256, 128);
      // Bright studio light bands for crisp car paint highlights
      ctx.fillStyle = 'rgba(255,255,255,0.85)';
      ctx.fillRect(30, 14, 70, 6);
      ctx.fillRect(156, 14, 70, 6);
      const eqTex = new THREE.CanvasTexture(c);
      eqTex.mapping = THREE.EquirectangularReflectionMapping;
      if (THREE.SRGBColorSpace) eqTex.colorSpace = THREE.SRGBColorSpace;
      const pmrem = new THREE.PMREMGenerator(rendererRef);
      pmrem.compileEquirectangularShader();
      const rt = pmrem.fromEquirectangular(eqTex);
      eqTex.dispose();
      pmrem.dispose();
      return rt.texture;
    } catch (_) {
      return null;
    }
  }

  function createAsphaltTexture() {
    const c = document.createElement('canvas');
    c.width = 512;
    c.height = 512;
    const ctx = c.getContext('2d');

    // Deep realistic weathered asphalt base
    ctx.fillStyle = '#1d2432';
    ctx.fillRect(0, 0, 512, 512);

    // Aggregate micro-texture
    for (let i = 0; i < 1800; i++) {
      ctx.fillStyle = i % 2 === 0 ? 'rgba(255,255,255,0.04)' : 'rgba(0,0,0,0.08)';
      ctx.fillRect((i * 73) % 512, (i * 41) % 512, 2, 3);
    }

    // Tire wear tracks across 4 lanes
    ctx.fillStyle = 'rgba(8,12,20,0.34)';
    [76, 192, 320, 436].forEach(function (lx) {
      ctx.fillRect(lx - 18, 0, 36, 512);
    });

    // FIA Red/White racing rumble curbs along outer shoulders
    for (let y = 0; y < 512; y += 32) {
      ctx.fillStyle = (y / 32) % 2 === 0 ? '#ef4444' : '#f8fafc';
      ctx.fillRect(0, y, 16, 32);
      ctx.fillRect(496, y, 16, 32);
    }

    // Solid safety amber-white edge lines
    ctx.fillStyle = '#fbbf24';
    ctx.fillRect(22, 0, 7, 512);
    ctx.fillRect(483, 0, 7, 512);

    // Crisp dashed lane markings (3 lane dividers -> 4 wide lanes!)
    ctx.fillStyle = '#f8fafc';
    for (let y = 16; y < 512; y += 128) {
      ctx.fillRect(134, y, 7, 68);
      ctx.fillRect(371, y, 7, 68);
    }
    // Center double yellow/gold divider with reflective cat-eye studs
    ctx.fillStyle = '#fde047';
    ctx.fillRect(249, 0, 5, 512);
    ctx.fillRect(258, 0, 5, 512);
    ctx.fillStyle = '#7dd3fc';
    for (let y = 32; y < 512; y += 128) {
      ctx.fillRect(135, y, 5, 6);
      ctx.fillRect(372, y, 5, 6);
    }

    const tex = new THREE.CanvasTexture(c);
    tex.wrapS = THREE.ClampToEdgeWrapping;
    tex.wrapT = THREE.RepeatWrapping;
    tex.minFilter = THREE.LinearFilter;
    return tex;
  }

  function createTerrainTexture() {
    const c = document.createElement('canvas');
    c.width = 256;
    c.height = 256;
    const ctx = c.getContext('2d');
    const g = ctx.createLinearGradient(0, 0, 256, 0);
    g.addColorStop(0.0, '#14261f');
    g.addColorStop(0.35, '#1e3528');
    g.addColorStop(0.7, '#28362a');
    g.addColorStop(1.0, '#16202c');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, 256, 256);
    for (let i = 0; i < 650; i++) {
      ctx.fillStyle = i % 3 === 0 ? 'rgba(16,185,129,0.08)' : 'rgba(15,23,42,0.18)';
      ctx.fillRect((i * 53) % 256, (i * 37) % 256, 5, 3);
    }
    const tex = new THREE.CanvasTexture(c);
    tex.wrapS = THREE.RepeatWrapping;
    tex.wrapT = THREE.RepeatWrapping;
    tex.minFilter = THREE.LinearFilter;
    return tex;
  }

  function createCheckeredBannerTexture() {
    const c = document.createElement('canvas');
    c.width = 256;
    c.height = 64;
    const ctx = c.getContext('2d');
    const sq = 16;
    for (let y = 0; y < 64; y += sq) {
      for (let x = 0; x < 256; x += sq) {
        ctx.fillStyle = ((x / sq) + (y / sq)) % 2 === 0 ? '#ffffff' : '#0f172a';
        ctx.fillRect(x, y, sq, sq);
      }
    }
    ctx.fillStyle = 'rgba(245, 158, 11, 0.9)';
    ctx.fillRect(0, 0, 256, 6);
    ctx.fillRect(0, 58, 256, 6);
    const tex = new THREE.CanvasTexture(c);
    tex.minFilter = THREE.LinearFilter;
    return tex;
  }

  function createSkylineTexture() {
    const c = document.createElement('canvas');
    c.width = 64;
    c.height = 128;
    const ctx = c.getContext('2d');
    ctx.fillStyle = '#0f172a';
    ctx.fillRect(0, 0, 64, 128);
    for (let y = 8; y < 120; y += 11) {
      for (let x = 6; x < 58; x += 10) {
        if ((x * 7 + y * 13) % 5 !== 0) {
          ctx.fillStyle = (x + y) % 3 === 0 ? '#7dd3fc' : ((x + y) % 2 === 0 ? '#fde047' : '#fb923c');
          ctx.fillRect(x, y, 5, 5);
        }
      }
    }
    const tex = new THREE.CanvasTexture(c);
    tex.minFilter = THREE.LinearFilter;
    return tex;
  }

  function initThree() {
    const canvas = document.getElementById('race-webgl-canvas');
    renderer = new THREE.WebGLRenderer({
      canvas: canvas,
      antialias: false,
      powerPreference: 'high-performance',
      stencil: false
    });
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.4));
    renderer.setSize(window.innerWidth, window.innerHeight);
    if (THREE.ACESFilmicToneMapping) {
      renderer.toneMapping = THREE.ACESFilmicToneMapping;
      renderer.toneMappingExposure = 1.12;
    }

    scene = new THREE.Scene();
    scene.background = createSunsetSkyTexture();
    scene.fog = new THREE.FogExp2(0x28193d, 0.0024);

    const envTex = createEnvReflectionTexture(renderer);
    if (envTex) scene.environment = envTex;

    camera = new THREE.PerspectiveCamera(68, window.innerWidth / window.innerHeight, 0.4, 420);

    const hemi = new THREE.HemisphereLight(0xfed7aa, 0x1e293b, 1.35);
    scene.add(hemi);

    const sunDir = new THREE.DirectionalLight(0xfff1d6, 1.85);
    sunDir.position.set(42, 80, 30);
    scene.add(sunDir);

    const rimDir = new THREE.DirectionalLight(0x38bdf8, 0.75);
    rimDir.position.set(-38, 28, -45);
    scene.add(rimDir);

    if (typeof THREE.GLTFLoader === 'function') {
      gltfLoader = new THREE.GLTFLoader();
    }

    // Distant warm sunset horizon solar disc + corona
    horizonSunGroup = new THREE.Group();
    const sunOuter = new THREE.Mesh(
      new THREE.CircleGeometry(62, 24),
      new THREE.MeshBasicMaterial({ color: 0xf97316, transparent: true, opacity: 0.28, fog: false })
    );
    const sunCore = new THREE.Mesh(
      new THREE.CircleGeometry(38, 24),
      new THREE.MeshBasicMaterial({ color: 0xfde047, fog: false })
    );
    sunCore.position.z = 0.2;
    horizonSunGroup.add(sunOuter, sunCore);
    horizonSunGroup.name = 'horizon_sun';
    scene.add(horizonSunGroup);

    const asphaltTex = createAsphaltTexture();
    const terrainTex = createTerrainTexture();
    const skylineTex = createSkylineTexture();

    sharedMats = {
      asphalt: new THREE.MeshStandardMaterial({ map: asphaltTex, roughness: 0.78, metalness: 0.08 }),
      terrain: new THREE.MeshLambertMaterial({ map: terrainTex }),
      mountain: new THREE.MeshLambertMaterial({ color: 0x1e1b38 }),
      trunk: new THREE.MeshLambertMaterial({ color: 0x451a03 }),
      foliage: new THREE.MeshLambertMaterial({ color: 0x15803d }),
      shoulder: new THREE.MeshBasicMaterial({ color: 0x38bdf8 }),
      lampGlow: new THREE.MeshBasicMaterial({ color: 0xfef08a }),
      neonPink: new THREE.MeshBasicMaterial({ color: 0xf472b6 }),
      stripe: new THREE.MeshBasicMaterial({ color: 0xfef08a }),
      barrier: new THREE.MeshStandardMaterial({ color: 0x64748b, roughness: 0.45, metalness: 0.55 }),
      concrete: new THREE.MeshLambertMaterial({ color: 0x94a3b8 }),
      pole: new THREE.MeshStandardMaterial({ color: 0x475569, metalness: 0.7, roughness: 0.35 }),
      pillar: new THREE.MeshBasicMaterial({ map: skylineTex }),
      wheel: new THREE.MeshLambertMaterial({ color: 0x0b1120 }),
      rim: new THREE.MeshBasicMaterial({ color: 0xfbbf24 }),
      glass: new THREE.MeshLambertMaterial({ color: 0x0f172a }),
      tailLight: new THREE.MeshBasicMaterial({ color: 0xff2a55 }),
      headLight: new THREE.MeshBasicMaterial({ color: 0xfef9c3 }),
      nitroFlame: new THREE.MeshBasicMaterial({ color: 0x38bdf8 }),
      cone: new THREE.MeshLambertMaterial({ color: 0xf97316 }),
      oil: new THREE.MeshStandardMaterial({ color: 0x070a12, roughness: 0.12, metalness: 0.85 }),
      barrel: new THREE.MeshLambertMaterial({ color: 0xef4444 }),
      boost: new THREE.MeshBasicMaterial({ color: 0x10b981 }),
      boostChevron: new THREE.MeshBasicMaterial({ color: 0x6ee7b7 }),
      van: new THREE.MeshLambertMaterial({ color: 0x64748b }),
      gunMetal: new THREE.MeshStandardMaterial({ color: 0x475569, metalness: 0.8, roughness: 0.3 }),
      rocketPod: new THREE.MeshLambertMaterial({ color: 0xdc2626 }),
      bulletVulcan: new THREE.MeshBasicMaterial({ color: 0xfbbf24 }),
      bulletPlasma: new THREE.MeshBasicMaterial({ color: 0x38bdf8 }),
      nitroCore: new THREE.MeshBasicMaterial({ color: 0x38bdf8, transparent: true, opacity: 0.85, blending: THREE.AdditiveBlending, depthWrite: false }),
      nitroAccent: new THREE.MeshBasicMaterial({ color: 0xfde047, transparent: true, opacity: 0.85, blending: THREE.AdditiveBlending, depthWrite: false }),
      smokeLight: new THREE.MeshBasicMaterial({ color: 0xe2e8f0, transparent: true, opacity: 0.45, depthWrite: false }),
      smokeDark: new THREE.MeshBasicMaterial({ color: 0x475569, transparent: true, opacity: 0.56, depthWrite: false }),
      sparkGold: new THREE.MeshBasicMaterial({ color: 0xfbbf24 }),
      sparkOrange: new THREE.MeshBasicMaterial({ color: 0xf97316 }),
      debrisMetal: new THREE.MeshStandardMaterial({ color: 0x94a3b8, metalness: 0.75, roughness: 0.35 }),
      debrisDark: new THREE.MeshLambertMaterial({ color: 0x334155 }),
      skid: new THREE.MeshBasicMaterial({ color: 0x090d16, transparent: true, opacity: 0.52, depthWrite: false }),
      explosion: new THREE.MeshBasicMaterial({ color: 0xf97316, transparent: true, opacity: 0.88, depthWrite: false })
    };

    sharedGeos = {
      nitroStreak: new THREE.BoxGeometry(0.24, 0.2, 1.55),
      spark: new THREE.BoxGeometry(0.16, 0.16, 0.52),
      debris: new THREE.BoxGeometry(0.32, 0.14, 0.42),
      skid: new THREE.PlaneGeometry(0.34, 2.2),
      smoke: new THREE.SphereGeometry(0.42, 6, 5),
      bullet: new THREE.BoxGeometry(0.22, 0.22, 2.1),
      rocket: new THREE.CylinderGeometry(0.18, 0.24, 1.45, 7),
      explosion: new THREE.SphereGeometry(1.0, 9, 8),
      cone: new THREE.ConeGeometry(0.55, 1.35, 7),
      barrier: new THREE.BoxGeometry(3.2, 1.25, 0.9),
      barrel: new THREE.CylinderGeometry(0.65, 0.65, 1.5, 8),
      oil: new THREE.CylinderGeometry(2.1, 2.1, 0.08, 12),
      boost: new THREE.BoxGeometry(3.2, 0.12, 5.0),
      van: new THREE.BoxGeometry(2.3, 1.85, 5.0),
      wheel: new THREE.CylinderGeometry(0.44, 0.44, 0.36, 10),
      rimHub: new THREE.CylinderGeometry(0.24, 0.24, 0.39, 8)
    };
    sharedGeos.wheel.rotateZ(Math.PI / 2);
    sharedGeos.rimHub.rotateZ(Math.PI / 2);
    sharedGeos.rocket.rotateX(Math.PI / 2);
    sharedGeos.skid.rotateX(-Math.PI / 2);

    buildRoadPool();
    buildGarageStage();
    initEffectPools();
    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.init(scene, 'nitro-hud-particles');
    }
    window.addEventListener('resize', onResize);
    camTargetVec = new THREE.Vector3();
    clock = new THREE.Clock();

    // Warm-preload player's current vehicle immediately
    preloadVehicleModel(config.carBodyId);
    refreshGarageTurntable(config.carBodyId);
  }

  function initEffectPools() {
    effectPools = {
      nitro: [],
      smoke: [],
      spark: [],
      debris: [],
      skid: [],
      bullet: [],
      rocket: [],
      explosion: []
    };

    for (let i = 0; i < 40; i++) {
      const m = new THREE.Mesh(i % 3 === 0 ? sharedGeos.spark : sharedGeos.nitroStreak, i % 3 === 0 ? sharedMats.nitroAccent : sharedMats.nitroCore);
      m.visible = false;
      scene.add(m);
      effectPools.nitro.push({ mesh: m, inUse: false, vx: 0, vy: 0, vz: 0, age: 0, maxAge: 0.25 });
    }
    for (let i = 0; i < 48; i++) {
      const m = new THREE.Mesh(sharedGeos.smoke, sharedMats.smokeLight);
      m.visible = false;
      scene.add(m);
      effectPools.smoke.push({ mesh: m, inUse: false, isSpark: false, vx: 0, vy: 0, vz: 0, age: 0, maxAge: 0.5 });
    }
    for (let i = 0; i < 36; i++) {
      const m = new THREE.Mesh(sharedGeos.spark, i % 2 === 0 ? sharedMats.sparkGold : sharedMats.sparkOrange);
      m.visible = false;
      scene.add(m);
      effectPools.spark.push({ mesh: m, inUse: false, isSpark: true, vx: 0, vy: 0, vz: 0, age: 0, maxAge: 0.32 });
    }
    for (let i = 0; i < 28; i++) {
      const m = new THREE.Mesh(sharedGeos.debris, i % 2 === 0 ? sharedMats.debrisMetal : sharedMats.debrisDark);
      m.visible = false;
      scene.add(m);
      effectPools.debris.push({ mesh: m, inUse: false, vx: 0, vy: 0, vz: 0, rx: 0, ry: 0, rz: 0, age: 0, maxAge: 1.1 });
    }
    for (let i = 0; i < 64; i++) {
      const m = new THREE.Mesh(sharedGeos.skid, sharedMats.skid);
      m.visible = false;
      scene.add(m);
      effectPools.skid.push({ mesh: m });
    }
    for (let i = 0; i < 40; i++) {
      const m = new THREE.Mesh(sharedGeos.bullet, sharedMats.bulletVulcan);
      m.visible = false;
      scene.add(m);
      effectPools.bullet.push({ mesh: m, inUse: false });
    }
    for (let i = 0; i < 14; i++) {
      const m = new THREE.Mesh(sharedGeos.rocket, sharedMats.rim);
      m.visible = false;
      scene.add(m);
      effectPools.rocket.push({ mesh: m, inUse: false });
    }
    for (let i = 0; i < 10; i++) {
      const m = new THREE.Mesh(sharedGeos.explosion, sharedMats.explosion);
      m.visible = false;
      scene.add(m);
      effectPools.explosion.push({ mesh: m, inUse: false, age: 0, maxAge: 0.5, maxScale: 5.5 });
    }
  }

  function acquireFromPool(pool) {
    if (!pool) return null;
    for (let i = 0; i < pool.length; i++) {
      if (!pool[i].inUse) {
        pool[i].inUse = true;
        pool[i].mesh.visible = true;
        return pool[i];
      }
    }
    return null;
  }

  function onResize() {
    if (!renderer || !camera) return;
    camera.aspect = window.innerWidth / window.innerHeight;
    camera.updateProjectionMatrix();
    renderer.setSize(window.innerWidth, window.innerHeight);
    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.resize();
    }
  }

  function buildRoadPool() {
    const roadGeo = new THREE.BoxGeometry(ROAD_HALF_WIDTH * 2, 0.5, SEG_LEN + 0.55);
    const curbGeo = new THREE.BoxGeometry(0.85, 0.42, SEG_LEN + 0.5);
    const railGeo = new THREE.BoxGeometry(0.22, 0.44, SEG_LEN + 0.45);
    const postGeo = new THREE.BoxGeometry(0.18, 0.95, 0.18);
    const terrainGeo = new THREE.PlaneGeometry(88, SEG_LEN + 1.2);
    terrainGeo.rotateX(-Math.PI / 2);

    const gantryPostGeo = new THREE.BoxGeometry(0.45, 9.2, 0.45);
    const gantryBarGeo = new THREE.BoxGeometry(ROAD_HALF_WIDTH * 2 + 2.8, 0.48, 0.65);
    const lampArmGeo = new THREE.BoxGeometry(2.6, 0.16, 0.16);
    const lampHeadGeo = new THREE.BoxGeometry(0.9, 0.14, 0.45);
    const pillarGeo = new THREE.BoxGeometry(8.5, 42, 8.5);
    const ridgeGeo = new THREE.ConeGeometry(28, 34, 5);
    const treeTrunkGeo = new THREE.CylinderGeometry(0.28, 0.42, 3.6, 6);
    const treeCrownGeo = new THREE.ConeGeometry(2.1, 5.2, 7);

    for (let i = 0; i < VISIBLE_SEGMENTS; i++) {
      const grp = new THREE.Group();

      // Multi-lane textured asphalt slab
      const roadMesh = new THREE.Mesh(roadGeo, sharedMats.asphalt);
      roadMesh.position.y = -0.25;
      grp.add(roadMesh);

      // Flanking coastal/valley embankments so highway never floats in void
      const leftGround = new THREE.Mesh(terrainGeo, sharedMats.terrain);
      leftGround.position.set(-ROAD_HALF_WIDTH - 44, -0.35, 0);
      const rightGround = new THREE.Mesh(terrainGeo, sharedMats.terrain);
      rightGround.position.set(ROAD_HALF_WIDTH + 44, -0.35, 0);
      grp.add(leftGround, rightGround);

      // Concrete Jersey shoulders + Steel W-Beam Guardrails + Posts
      [-1, 1].forEach(function (side) {
        const curb = new THREE.Mesh(curbGeo, sharedMats.concrete);
        curb.position.set(side * (ROAD_HALF_WIDTH + 0.42), 0.12, 0);
        const rail = new THREE.Mesh(railGeo, sharedMats.barrier);
        rail.position.set(side * (ROAD_HALF_WIDTH + 0.62), 0.72, 0);
        grp.add(curb, rail);

        const post = new THREE.Mesh(postGeo, sharedMats.pole);
        post.position.set(side * (ROAD_HALF_WIDTH + 0.74), 0.46, 0);
        grp.add(post);
      });

      // Highway Light Poles every 3rd segment
      if (i % 3 === 0) {
        [-1, 1].forEach(function (side) {
          const pole = new THREE.Mesh(gantryPostGeo, sharedMats.pole);
          pole.scale.set(0.55, 0.78, 0.55);
          pole.position.set(side * (ROAD_HALF_WIDTH + 1.4), 3.6, 0);
          const arm = new THREE.Mesh(lampArmGeo, sharedMats.pole);
          arm.position.set(side * (ROAD_HALF_WIDTH + 0.2), 7.1, 0);
          const lamp = new THREE.Mesh(lampHeadGeo, sharedMats.lampGlow);
          lamp.position.set(side * (ROAD_HALF_WIDTH - 0.8), 6.98, 0);
          grp.add(pole, arm, lamp);
        });
      }

      // Roadside trees / pines every 2nd segment
      if (i % 2 === 0) {
        const side = i % 4 === 0 ? -1 : 1;
        const treeX = side * (ROAD_HALF_WIDTH + 5.8 + (i % 3) * 2.2);
        const trunk = new THREE.Mesh(treeTrunkGeo, sharedMats.trunk);
        trunk.position.set(treeX, 1.5, 0);
        const crown = new THREE.Mesh(treeCrownGeo, sharedMats.foliage);
        crown.position.set(treeX, 4.9, 0);
        grp.add(trunk, crown);
      }

      // Highway Steel Truss Gantry Arches (every 6th segment)
      if (i % 6 === 0) {
        const neonMat = i % 12 === 0 ? sharedMats.shoulder : sharedMats.neonPink;
        const lPost = new THREE.Mesh(gantryPostGeo, sharedMats.pole);
        lPost.position.set(-ROAD_HALF_WIDTH - 1.2, 4.6, 0);
        const rPost = new THREE.Mesh(gantryPostGeo, sharedMats.pole);
        rPost.position.set(ROAD_HALF_WIDTH + 1.2, 4.6, 0);
        const topBar = new THREE.Mesh(gantryBarGeo, sharedMats.pole);
        topBar.position.set(0, 9.1, 0);
        const signTrim = new THREE.Mesh(new THREE.BoxGeometry(10.5, 0.9, 0.2), neonMat);
        signTrim.position.set(0, 8.9, 0.38);
        grp.add(lPost, rPost, topBar, signTrim);
      }

      // Distant Mountain Silhouettes & Lit Metropolis Skyline Towers
      if (i % 5 === 0) {
        const side = i % 10 === 0 ? -1 : 1;
        const ridge = new THREE.Mesh(ridgeGeo, sharedMats.mountain);
        ridge.position.set(side * (ROAD_HALF_WIDTH + 48 + (i % 3) * 8), 14, 0);
        grp.add(ridge);
      }
      if (i % 4 === 1) {
        const side = i % 8 === 1 ? -1 : 1;
        const pillar = new THREE.Mesh(pillarGeo, sharedMats.pillar);
        pillar.position.set(side * (ROAD_HALF_WIDTH + 24 + (i % 3) * 7), 18, 0);
        grp.add(pillar);
      }

      scene.add(grp);
      roadSegments.push(grp);
    }

    // Checkered Grandstand Finish Arch
    finishArchGroup = new THREE.Group();
    const archLeft = new THREE.Mesh(new THREE.BoxGeometry(1.5, 12.0, 1.5), sharedMats.rim);
    archLeft.position.set(-ROAD_HALF_WIDTH - 0.5, 6.0, 0);
    const archRight = new THREE.Mesh(new THREE.BoxGeometry(1.5, 12.0, 1.5), sharedMats.rim);
    archRight.position.set(ROAD_HALF_WIDTH + 0.5, 6.0, 0);
    const archTop = new THREE.Mesh(
      new THREE.BoxGeometry(ROAD_HALF_WIDTH * 2 + 3.0, 2.8, 1.8),
      new THREE.MeshBasicMaterial({ map: createCheckeredBannerTexture() })
    );
    archTop.position.set(0, 11.2, 0);
    finishArchGroup.add(archLeft, archRight, archTop);
    scene.add(finishArchGroup);
  }

  function buildGarageStage() {
    garageStageGroup = new THREE.Group();
    garageStageGroup.position.set(0, 500, 0); // Isolated cleanly above world so zero overlap with highway

    const floor = new THREE.Mesh(
      new THREE.CylinderGeometry(18, 18, 0.3, 36),
      new THREE.MeshStandardMaterial({ color: 0x0b1222, roughness: 0.28, metalness: 0.65 })
    );
    floor.position.y = -0.15;

    const turntable = new THREE.Mesh(
      new THREE.CylinderGeometry(5.6, 5.9, 0.22, 40),
      new THREE.MeshStandardMaterial({ color: 0x162038, roughness: 0.22, metalness: 0.78 })
    );
    turntable.position.y = 0.05;

    const ringGlow = new THREE.Mesh(
      new THREE.TorusGeometry(5.75, 0.09, 8, 48),
      new THREE.MeshBasicMaterial({ color: 0x38bdf8 })
    );
    ringGlow.rotation.x = Math.PI / 2;
    ringGlow.position.y = 0.16;

    const outerRing = new THREE.Mesh(
      new THREE.TorusGeometry(7.2, 0.06, 8, 48),
      new THREE.MeshBasicMaterial({ color: 0xf59e0b })
    );
    outerRing.rotation.x = Math.PI / 2;
    outerRing.position.y = 0.03;

    const stageSpot = new THREE.PointLight(0xfef3c7, 2.2, 26);
    stageSpot.position.set(3.5, 6.5, 4.5);
    const stageRim = new THREE.PointLight(0x38bdf8, 1.6, 22);
    stageRim.position.set(-4.5, 3.8, -5.0);

    garageStageGroup.add(floor, turntable, ringGlow, outerRing, stageSpot, stageRim);
    scene.add(garageStageGroup);
  }

  // --- GLB Loading & Vehicle Rigging ---
  function preloadVehicleModel(bodyId) {
    if (!gltfLoader) return Promise.resolve(null);
    if (vehicleTemplateCache[bodyId]) return Promise.resolve(vehicleTemplateCache[bodyId]);
    if (vehicleLoadPromises[bodyId]) return vehicleLoadPromises[bodyId];

    const url = 'models/' + bodyId + '.glb';
    vehicleLoadPromises[bodyId] = new Promise(function (resolve) {
      gltfLoader.load(
        url,
        function (gltf) {
          vehicleTemplateCache[bodyId] = gltf.scene;
          resolve(gltf.scene);
        },
        undefined,
        function () {
          resolve(null);
        }
      );
    });
    return vehicleLoadPromises[bodyId];
  }

  function bindVehicleRigFromNode(rootObj, gunId, launcherId) {
    const rig = {
      root: rootObj,
      wheels: [],
      frontWheels: [],
      wheelRadius: 0.42,
      armorKit: null,
      armorBaseZ: 0,
      gunBay: null,
      gunHatchL: null,
      gunHatchR: null,
      gunTurret: null,
      gunTurretBaseY: 0,
      gunBarrels: null,
      gunBarrelsBaseZ: 0,
      gunMuzzleGlow: null,
      gunOptic: null,
      launcherPodL: null,
      launcherPodR: null,
      launcherLBaseX: 0,
      launcherRBaseX: 0,
      launcherBaseY: 0,
      flameL: null,
      flameR: null
    };

    const gunMatColor = gunId === 'car_gun_plasma' ? 0x38bdf8 : 0xfbbf24;
    const launcherMatColor = launcherId === 'car_launcher_hellfire' ? 0xec4899 : 0xef4444;

    rootObj.traverse(function (node) {
      const n = node.name || '';
      if (n.indexOf('Wheel_') === 0) {
        rig.wheels.push(node);
        if (n.indexOf('Wheel_F') === 0) rig.frontWheels.push(node);
      } else if (n === 'Mod_ArmorKit') {
        rig.armorKit = node;
        rig.armorBaseZ = node.position.z;
      } else if (n === 'Mod_GunBay') {
        rig.gunBay = node;
      } else if (n === 'Gun_Hatch_L') {
        rig.gunHatchL = node;
      } else if (n === 'Gun_Hatch_R') {
        rig.gunHatchR = node;
      } else if (n === 'Gun_Turret') {
        rig.gunTurret = node;
        rig.gunTurretBaseY = node.position.y;
      } else if (n === 'Gun_Barrels') {
        rig.gunBarrels = node;
        rig.gunBarrelsBaseZ = node.position.z;
      } else if (n === 'Gun_MuzzleGlow') {
        rig.gunMuzzleGlow = node;
        if (node.material) {
          node.material = node.material.clone();
          if (node.material.emissive) node.material.emissive.setHex(gunMatColor);
          if (node.material.color) node.material.color.setHex(gunMatColor);
        }
      } else if (n === 'Gun_Optic' && node.material && gunId === 'car_gun_plasma') {
        node.material = node.material.clone();
        if (node.material.emissive) node.material.emissive.setHex(0x38bdf8);
      } else if (n === 'Launcher_Pod_L') {
        rig.launcherPodL = node;
        rig.launcherLBaseX = node.position.x;
        rig.launcherBaseY = node.position.y;
      } else if (n === 'Launcher_Pod_R') {
        rig.launcherPodR = node;
        rig.launcherRBaseX = node.position.x;
        rig.launcherBaseY = node.position.y;
      } else if (n.indexOf('Launcher_Housing_') === 0 && node.material && !isNoLauncher(launcherId)) {
        node.material = node.material.clone();
        if (node.material.color) node.material.color.setHex(launcherMatColor);
      }
    });

    // Attach nitro exhaust cones behind Nitro_Nozzles
    const box = new THREE.Box3().setFromObject(rootObj);
    const backZ = isFinite(box.max.z) ? box.max.z + 0.45 : 2.75;
    const widthX = isFinite(box.max.x) ? (box.max.x - box.min.x) * 0.22 : 0.46;
    const flameGeo = new THREE.ConeGeometry(0.24, 1.4, 7);
    flameGeo.rotateX(Math.PI / 2);
    const flameL = new THREE.Mesh(flameGeo, sharedMats.nitroFlame);
    flameL.position.set(-widthX, 0.40, backZ);
    flameL.visible = false;
    const flameR = new THREE.Mesh(flameGeo, sharedMats.nitroFlame);
    flameR.position.set(widthX, 0.40, backZ);
    flameR.visible = false;
    rootObj.add(flameL, flameR);
    rig.flameL = flameL;
    rig.flameR = flameR;

    // Start weapons retracted neatly inside vehicle until player clicks Gun or Launcher!
    applyWeaponRigPose(rig, 0, 0, 0, 0, 0);
    return rig;
  }

  function applyWeaponRigPose(rig, gunDeploy, launcherDeploy, gunSpin, gunRecoil, launcherRecoil) {
    if (!rig) return;

    // Armor kit subtle pop when either weapon deploys
    const combatActive = Math.max(gunDeploy, launcherDeploy);
    if (rig.armorKit) {
      rig.armorKit.position.z = rig.armorBaseZ - combatActive * 0.08;
    }

    // Gun Bay Hatches swing open & Turret elevates + Barrels extend forward
    if (rig.gunHatchL) rig.gunHatchL.rotation.z = gunDeploy * 1.38;
    if (rig.gunHatchR) rig.gunHatchR.rotation.z = -gunDeploy * 1.38;
    if (rig.gunTurret) {
      rig.gunTurret.visible = gunDeploy > 0.02;
      const sc = 0.08 + gunDeploy * 0.92;
      rig.gunTurret.scale.set(sc, sc, sc);
      rig.gunTurret.position.y = rig.gunTurretBaseY - 0.14 + gunDeploy * 0.34;
    }
    if (rig.gunBarrels) {
      rig.gunBarrels.position.z = rig.gunBarrelsBaseZ + 0.22 - gunDeploy * 0.36 + (gunRecoil || 0);
      rig.gunBarrels.rotation.z = gunSpin || 0;
    }
    if (rig.gunMuzzleGlow) {
      rig.gunMuzzleGlow.visible = gunDeploy > 0.45;
      const pulse = (gunRecoil || 0) > 0.02 ? 1.85 : 1.0;
      rig.gunMuzzleGlow.scale.set(pulse, pulse, pulse);
    }

    // Side/Bed 4-Tube Rocket Pods swing outward & pitch up!
    if (rig.launcherPodL) {
      rig.launcherPodL.visible = launcherDeploy > 0.02;
      const sc = 0.08 + launcherDeploy * 0.92;
      rig.launcherPodL.scale.set(sc, sc, sc);
      rig.launcherPodL.position.x = rig.launcherLBaseX + 0.24 - launcherDeploy * 0.56;
      rig.launcherPodL.position.y = rig.launcherBaseY - 0.12 + launcherDeploy * 0.24;
      rig.launcherPodL.position.z = launcherRecoil || 0;
      rig.launcherPodL.rotation.x = launcherDeploy * 0.09;
    }
    if (rig.launcherPodR) {
      rig.launcherPodR.visible = launcherDeploy > 0.02;
      const sc = 0.08 + launcherDeploy * 0.92;
      rig.launcherPodR.scale.set(sc, sc, sc);
      rig.launcherPodR.position.x = rig.launcherRBaseX - 0.24 + launcherDeploy * 0.56;
      rig.launcherPodR.position.y = rig.launcherBaseY - 0.12 + launcherDeploy * 0.24;
      rig.launcherPodR.position.z = launcherRecoil || 0;
      rig.launcherPodR.rotation.x = launcherDeploy * 0.09;
    }
  }

  function createFallbackCarMesh(bodyColorHex, gunId, launcherId) {
    const carGroup = new THREE.Group();
    const chassisGroup = new THREE.Group();
    carGroup.add(chassisGroup);

    const paintMat = new THREE.MeshStandardMaterial({ color: bodyColorHex, roughness: 0.35, metalness: 0.55 });
    const glowMat = new THREE.MeshBasicMaterial({ color: bodyColorHex, transparent: true, opacity: 0.38, depthWrite: false });

    const underglow = new THREE.Mesh(new THREE.PlaneGeometry(2.5, 4.8), glowMat);
    underglow.rotation.x = -Math.PI / 2;
    underglow.position.y = 0.05;
    carGroup.add(underglow);

    const lower = new THREE.Mesh(new THREE.BoxGeometry(2.24, 0.66, 4.7), paintMat);
    lower.position.y = 0.58;
    const cabin = new THREE.Mesh(new THREE.BoxGeometry(1.72, 0.52, 2.0), sharedMats.glass);
    cabin.position.set(0, 1.18, 0.15);
    const wing = new THREE.Mesh(new THREE.BoxGeometry(2.26, 0.12, 0.54), paintMat);
    wing.position.set(0, 1.38, 2.1);
    chassisGroup.add(lower, cabin, wing);

    const flameGeo = new THREE.ConeGeometry(0.24, 1.3, 7);
    flameGeo.rotateX(Math.PI / 2);
    const flameL = new THREE.Mesh(flameGeo, sharedMats.nitroFlame);
    flameL.position.set(-0.46, 0.44, 2.85);
    flameL.visible = false;
    const flameR = new THREE.Mesh(flameGeo, sharedMats.nitroFlame);
    flameR.position.set(0.46, 0.44, 2.85);
    flameR.visible = false;
    chassisGroup.add(flameL, flameR);

    const wheels = [];
    [[-1.12, 0.44, -1.45], [1.12, 0.44, -1.45], [-1.12, 0.44, 1.45], [1.12, 0.44, 1.45]].forEach(function (off) {
      const wGrp = new THREE.Group();
      wGrp.position.set(off[0], off[1], off[2]);
      wGrp.add(new THREE.Mesh(sharedGeos.wheel, sharedMats.wheel));
      wGrp.add(new THREE.Mesh(sharedGeos.rimHub, sharedMats.rim));
      carGroup.add(wGrp);
      wheels.push(wGrp);
    });

    return {
      group: carGroup,
      chassis: chassisGroup,
      wheels: wheels,
      frontWheels: [wheels[0], wheels[1]],
      flameL: flameL,
      flameR: flameR,
      rig: null
    };
  }

  function createCarMesh(bodyId, bodyColorHex, gunId, launcherId) {
    const carGroup = new THREE.Group();
    const chassisGroup = new THREE.Group();
    carGroup.add(chassisGroup);

    const spec = BODY_SPECS[bodyId] || BODY_SPECS.car_body_interceptor;
    const underglow = new THREE.Mesh(
      new THREE.PlaneGeometry(spec.halfW * 2.15, spec.halfL * 2.05),
      new THREE.MeshBasicMaterial({ color: bodyColorHex, transparent: true, opacity: 0.34, depthWrite: false })
    );
    underglow.rotation.x = -Math.PI / 2;
    underglow.position.y = 0.04;
    carGroup.add(underglow);

    // Build fallback immediately so racer is never invisible even on frame 0
    const fallback = createFallbackCarMesh(bodyColorHex, gunId, launcherId);
    chassisGroup.add(fallback.group);

    const handle = {
      group: carGroup,
      chassis: chassisGroup,
      wheels: fallback.wheels,
      frontWheels: fallback.frontWheels,
      flameL: fallback.flameL,
      flameR: fallback.flameR,
      rig: null
    };

    preloadVehicleModel(bodyId).then(function (template) {
      if (!template || !handle.chassis) return;
      const cloned = template.clone(true);
      const rig = bindVehicleRigFromNode(cloned, gunId, launcherId);
      handle.chassis.remove(fallback.group);
      handle.chassis.add(cloned);
      handle.rig = rig;
      handle.wheels = rig.wheels;
      handle.frontWheels = rig.frontWheels;
      handle.flameL = rig.flameL;
      handle.flameR = rig.flameR;
    });

    return handle;
  }

  // --- 3D Garage Showroom Turntable ---
  function refreshGarageTurntable(bodyId) {
    if (!garageStageGroup) return;
    garagePreviewBodyId = bodyId || config.carBodyId;
    const spec = BODY_SPECS[garagePreviewBodyId] || BODY_SPECS.car_body_interceptor;
    setText('stage-vehicle-title', spec.name + ' (' + spec.cls + ')');
    setText('stage-vehicle-stats', spec.maxKmh + ' KM/H • ' + spec.mass + ' KG • ' + (spec.price <= 0 ? 'FREE' : '🪙 ' + spec.price));

    if (garagePreviewRig && garagePreviewRig.root) {
      garageStageGroup.remove(garagePreviewRig.root);
      garagePreviewRig = null;
    }

    preloadVehicleModel(garagePreviewBodyId).then(function (template) {
      if (!garageStageGroup || garagePreviewBodyId !== bodyId) return;
      if (!template) return;
      const cloned = template.clone(true);
      const rig = bindVehicleRigFromNode(cloned, config.carGunId, config.carLauncherId);
      cloned.position.set(0, 0.16, 0);
      garageStageGroup.add(cloned);
      garagePreviewRig = rig;
      applyWeaponRigPose(
        rig,
        garagePreviewState.gunOpen ? 1 : 0,
        garagePreviewState.launcherOpen ? 1 : 0,
        0, 0, 0
      );
    });
  }

  function toggleGarageWeaponPreview(kind) {
    if (kind === 'GUN') {
      garagePreviewState.gunOpen = !garagePreviewState.gunOpen;
    } else if (kind === 'LAUNCHER') {
      garagePreviewState.launcherOpen = !garagePreviewState.launcherOpen;
    }
    const gBtn = document.getElementById('btn-preview-gun');
    if (gBtn) gBtn.classList.toggle('active', garagePreviewState.gunOpen);
    const lBtn = document.getElementById('btn-preview-launcher');
    if (lBtn) lBtn.classList.toggle('active', garagePreviewState.launcherOpen);
    if (window.RacingAudio && window.RacingAudio.playWeaponDeploy) {
      window.RacingAudio.playWeaponDeploy();
    }
  }

  function getOwnedSet() {
    const s = new Set(localOwnedSet);
    s.add('car_body_interceptor');
    if (config.ownedArmoryCsv) {
      config.ownedArmoryCsv.split(',').forEach(function (tok) {
        const clean = tok.trim().split(':')[0];
        if (clean) s.add(clean);
      });
    }
    return s;
  }

  function setGarageTab(tab, btn) {
    garageTab = tab || 'CARS';
    document.querySelectorAll('.garage-tab').forEach(function (el) { el.classList.remove('active'); });
    if (btn) btn.classList.add('active');
    renderGarageCatalog();
  }

  function handleGarageItemAction(itemId, category) {
    const owned = getOwnedSet();
    let price = 0;
    if (category === 'CARS') {
      price = (BODY_SPECS[itemId] || {}).price || 0;
    } else if (category === 'GUNS') {
      price = (GUN_SPECS[itemId] || {}).price || 0;
    } else {
      price = (LAUNCHER_SPECS[itemId] || {}).price || 0;
    }

    const isOwned = price <= 0 || owned.has(itemId);
    if (!isOwned && config.gameCoins < price) {
      showToast('🪙 Need ' + price + ' Coins! Race to earn more!');
      return;
    }

    if (window.AndroidRacing && window.AndroidRacing.buyOrEquipGarageItem) {
      window.AndroidRacing.buyOrEquipGarageItem(itemId);
      if (!isOwned && window.RacingAudio && window.RacingAudio.playPurchase) {
        window.RacingAudio.playPurchase();
      }
      // Optimistically update UI until Room Flow emits back
      if (!isOwned) {
        config.gameCoins = Math.max(0, config.gameCoins - price);
        localOwnedSet.add(itemId);
      }
    } else {
      // Standalone browser fallback
      if (!isOwned) {
        config.gameCoins = Math.max(0, config.gameCoins - price);
        localOwnedSet.add(itemId);
        if (window.RacingAudio && window.RacingAudio.playPurchase) window.RacingAudio.playPurchase();
      }
    }

    if (category === 'CARS') {
      config.carBodyId = itemId;
      refreshGarageTurntable(itemId);
    } else if (category === 'GUNS') {
      config.carGunId = itemId;
      garagePreviewState.gunOpen = true;
      refreshGarageTurntable(garagePreviewBodyId);
    } else {
      config.carLauncherId = itemId;
      garagePreviewState.launcherOpen = true;
      refreshGarageTurntable(garagePreviewBodyId);
    }
    updateGarageUi();
  }

  function renderGarageCatalog() {
    const listEl = document.getElementById('garage-catalog-list');
    if (!listEl) return;
    const owned = getOwnedSet();
    listEl.innerHTML = '';

    if (garageTab === 'CARS') {
      Object.keys(BODY_SPECS).forEach(function (id) {
        const sp = BODY_SPECS[id];
        const isOwned = sp.price <= 0 || owned.has(id);
        const isEquipped = config.carBodyId === id;
        const isPreview = garagePreviewBodyId === id;

        const row = document.createElement('div');
        row.className = 'garage-item-row' + (isEquipped ? ' equipped' : isPreview ? ' previewing' : '');
        row.onclick = function () {
          refreshGarageTurntable(id);
          renderGarageCatalog();
        };

        const btnClass = isEquipped ? 'active' : isOwned ? 'equip' : ('buy' + (config.gameCoins < sp.price ? ' cant-afford' : ''));
        const btnText = isEquipped ? 'EQUIPPED' : isOwned ? 'EQUIP' : ('🪙 ' + sp.price);

        row.innerHTML =
          '<div class="g-item-info">' +
            '<span class="g-item-icon">' + sp.icon + '</span>' +
            '<div class="g-item-meta">' +
              '<div class="g-item-name">' + sp.name + '</div>' +
              '<div class="g-item-sub">' + sp.cls + ' • ' + sp.maxKmh + ' km/h • ' + sp.mass + 'kg</div>' +
            '</div>' +
          '</div>' +
          '<button class="g-item-btn ' + btnClass + '">' + btnText + '</button>';

        const btn = row.querySelector('button');
        btn.onclick = function (e) {
          e.stopPropagation();
          handleGarageItemAction(id, 'CARS');
        };
        listEl.appendChild(row);
      });
    } else if (garageTab === 'GUNS') {
      ['car_gun_none', 'car_gun_vulcan', 'car_gun_plasma'].forEach(function (id) {
        const sp = GUN_SPECS[id];
        const isOwned = sp.price <= 0 || owned.has(id);
        const isEquipped = (config.carGunId === id) || (isNoGun(config.carGunId) && id === 'car_gun_none');
        const row = document.createElement('div');
        row.className = 'garage-item-row' + (isEquipped ? ' equipped' : '');
        const btnClass = isEquipped ? 'active' : isOwned ? 'equip' : ('buy' + (config.gameCoins < sp.price ? ' cant-afford' : ''));
        const btnText = isEquipped ? 'EQUIPPED' : isOwned ? 'EQUIP' : ('🪙 ' + sp.price);
        row.innerHTML =
          '<div class="g-item-info">' +
            '<span class="g-item-icon">' + sp.icon + '</span>' +
            '<div class="g-item-meta">' +
              '<div class="g-item-name">' + sp.name + '</div>' +
              '<div class="g-item-sub">' + sp.desc + '</div>' +
            '</div>' +
          '</div>' +
          '<button class="g-item-btn ' + btnClass + '">' + btnText + '</button>';
        row.querySelector('button').onclick = function (e) {
          e.stopPropagation();
          handleGarageItemAction(id, 'GUNS');
        };
        listEl.appendChild(row);
      });
    } else {
      ['car_launcher_none', 'car_launcher_viper', 'car_launcher_hellfire'].forEach(function (id) {
        const sp = LAUNCHER_SPECS[id];
        const isOwned = sp.price <= 0 || owned.has(id);
        const isEquipped = (config.carLauncherId === id) || (isNoLauncher(config.carLauncherId) && id === 'car_launcher_none');
        const row = document.createElement('div');
        row.className = 'garage-item-row' + (isEquipped ? ' equipped' : '');
        const btnClass = isEquipped ? 'active' : isOwned ? 'equip' : ('buy' + (config.gameCoins < sp.price ? ' cant-afford' : ''));
        const btnText = isEquipped ? 'EQUIPPED' : isOwned ? 'EQUIP' : ('🪙 ' + sp.price);
        row.innerHTML =
          '<div class="g-item-info">' +
            '<span class="g-item-icon">' + sp.icon + '</span>' +
            '<div class="g-item-meta">' +
              '<div class="g-item-name">' + sp.name + '</div>' +
              '<div class="g-item-sub">' + sp.desc + '</div>' +
            '</div>' +
          '</div>' +
          '<button class="g-item-btn ' + btnClass + '">' + btnText + '</button>';
        row.querySelector('button').onclick = function (e) {
          e.stopPropagation();
          handleGarageItemAction(id, 'LAUNCHERS');
        };
        listEl.appendChild(row);
      });
    }
  }

  function releasePoolArray(pool) {
    if (!pool) return;
    for (let i = 0; i < pool.length; i++) {
      pool[i].inUse = false;
      if (pool[i].mesh) pool[i].mesh.visible = false;
    }
  }

  function clearSceneEntities() {
    racers.forEach(function (r) { if (r.mesh) scene.remove(r.mesh.group); });
    obstacles.forEach(function (o) { if (o.mesh) scene.remove(o.mesh); });
    if (effectPools) {
      releasePoolArray(effectPools.nitro);
      releasePoolArray(effectPools.smoke);
      releasePoolArray(effectPools.spark);
      releasePoolArray(effectPools.debris);
      releasePoolArray(effectPools.bullet);
      releasePoolArray(effectPools.rocket);
      releasePoolArray(effectPools.explosion);
      if (effectPools.skid) {
        effectPools.skid.forEach(function (sk) { sk.mesh.visible = false; });
      }
    }
    if (window.NitroParticleSystem) window.NitroParticleSystem.clear();
    racers = [];
    obstacles = [];
    projectiles = [];
    explosions = [];
    nitroParticles = [];
    smokeParticles = [];
    debrisPieces = [];
    skidmarks = [];
    skidCursor = 0;
    cameraShake = 0;
    driftCamRoll = 0;
    driftCamLatOffset = 0;
    driftCamYawLead = 0;
    weaponCooldownUiState.gunWasCooling = false;
    weaponCooldownUiState.launcherWasCooling = false;
  }

  function triggerNitroIgnition(racer) {
    if (!racer || !racer.mesh) return;
    const now = performance.now();
    if (racer.lastNitroBurstTime && now - racer.lastNitroBurstTime < 180) return;
    racer.lastNitroBurstTime = now;
    racer.nitroFlareTimer = 0.34;
    racer.suspPitch = Math.max(racer.suspPitch || 0, 0.042);

    const yaw = -Math.atan(roadSlopeDerivX(racer.dist));
    const pitch = Math.atan(roadSlopeDerivY(racer.dist));
    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.triggerIgnitionBurst(
        racer.mesh.group.position,
        yaw,
        pitch,
        racer.speedMs,
        racer.isPlayer
      );
    }

    if (racer.isPlayer) {
      cameraShake = Math.max(cameraShake, 0.24);
      if (window.RacingAudio && window.RacingAudio.playNitroIgnite) {
        window.RacingAudio.playNitroIgnite();
      }
      const btn = document.getElementById('btn-nitro');
      if (btn) {
        btn.classList.add('igniting');
        setTimeout(function () {
          btn.classList.remove('igniting');
        }, 220);
      }
    }
  }

  function spawnNitroTrail(racer) {
    if (!scene || !effectPools || !racer.mesh) return;
    const yaw = -Math.atan(roadSlopeDerivX(racer.dist));
    const pitch = Math.atan(roadSlopeDerivY(racer.dist));
    const cx = racer.mesh.group.position.x;
    const cy = racer.mesh.group.position.y;
    const cz = racer.mesh.group.position.z;

    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.emitExhaustStream(
        racer.mesh.group.position,
        yaw,
        pitch,
        racer.speedMs,
        racer.isPlayer
      );
    }

    if (nitroParticles.length >= 36) return;
    const sinY = Math.sin(yaw);
    const cosY = Math.cos(yaw);
    for (let s = 0; s < 2; s++) {
      const slot = acquireFromPool(effectPools.nitro);
      if (!slot) break;
      const latOff = s === 0 ? -0.46 : 0.46;
      const backDist = (racer.halfL || 2.4) + 0.35 + Math.random() * 0.35;
      slot.mesh.position.set(
        cx + cosY * latOff + sinY * backDist,
        cy + 0.44 + (Math.random() - 0.5) * 0.12,
        cz - sinY * latOff + cosY * backDist
      );
      slot.mesh.rotation.set(pitch, yaw, 0);
      slot.mesh.scale.set(1, 1, 1);
      slot.vx = sinY * 18 + (Math.random() - 0.5) * 2.2;
      slot.vy = 0.4 + Math.random() * 0.9;
      slot.vz = cosY * 18;
      slot.age = 0;
      slot.maxAge = 0.2 + Math.random() * 0.12;
      nitroParticles.push(slot);
    }
  }

  function spawnSmokeOrSpark(x, y, z, isSpark, colorHex) {
    if (!scene || !effectPools) return;
    const pool = isSpark ? effectPools.spark : effectPools.smoke;
    const slot = acquireFromPool(pool);
    if (!slot) return;
    slot.isSpark = !!isSpark;
    if (!isSpark) {
      slot.mesh.material = (colorHex === 0x475569 || colorHex === 0x64748b) ? sharedMats.smokeDark : sharedMats.smokeLight;
      const s = 0.52 + Math.random() * 0.38;
      slot.mesh.scale.set(s, s, s);
    } else {
      slot.mesh.material = colorHex === 0xf97316 ? sharedMats.sparkOrange : sharedMats.sparkGold;
      slot.mesh.scale.set(1, 1, 1);
    }
    slot.mesh.position.set(x, y, z);
    slot.vx = (Math.random() - 0.5) * (isSpark ? 16 : 2.6);
    slot.vy = isSpark ? (3.5 + Math.random() * 6.5) : (2.0 + Math.random() * 2.2);
    slot.vz = (Math.random() - 0.5) * (isSpark ? 16 : 2.6);
    slot.age = 0;
    slot.maxAge = isSpark ? 0.34 : 0.62;
    smokeParticles.push(slot);
  }

  function spawnCrashDebris(x, y, z, count, forwardSpeed) {
    if (!scene || !effectPools || !effectPools.debris) return;
    const n = Math.min(8, count || 4);
    for (let i = 0; i < n; i++) {
      const slot = acquireFromPool(effectPools.debris);
      if (!slot) break;
      slot.mesh.position.set(x + (Math.random() - 0.5) * 1.4, y + 0.5 + Math.random() * 0.6, z + (Math.random() - 0.5) * 1.4);
      const sc = 0.75 + Math.random() * 0.9;
      slot.mesh.scale.set(sc, sc, sc);
      slot.vx = (Math.random() - 0.5) * 18;
      slot.vy = 5.5 + Math.random() * 8.5;
      slot.vz = -(forwardSpeed || 20) * 0.4 + (Math.random() - 0.5) * 14;
      slot.rx = (Math.random() - 0.5) * 14;
      slot.ry = (Math.random() - 0.5) * 14;
      slot.rz = (Math.random() - 0.5) * 14;
      slot.age = 0;
      slot.maxAge = 0.85 + Math.random() * 0.35;
      debrisPieces.push(slot);
    }
  }

  function spawnSkidmark(racer) {
    if (!effectPools || !effectPools.skid || !racer.mesh) return;
    const yaw = -Math.atan(roadSlopeDerivX(racer.dist));
    const pitch = Math.atan(roadSlopeDerivY(racer.dist));
    const cx = racer.mesh.group.position.x;
    const cy = roadElevationY(racer.dist) + 0.045;
    const cz = racer.mesh.group.position.z;
    const halfW = (racer.halfW || 1.0) * 0.82;
    const rearOff = (racer.halfL || 2.2) * 0.62;
    const sinY = Math.sin(yaw);
    const cosY = Math.cos(yaw);

    [-1, 1].forEach(function (side) {
      const sk = effectPools.skid[skidCursor % effectPools.skid.length];
      skidCursor++;
      sk.mesh.visible = true;
      sk.mesh.position.set(cx + cosY * (side * halfW) + sinY * rearOff, cy, cz - sinY * (side * halfW) + cosY * rearOff);
      sk.mesh.rotation.set(pitch, yaw + (racer.driftSlip || 0), 0);
    });
  }

  function spawnTireSmoke(racer) {
    if (!scene || !effectPools || !racer.mesh || smokeParticles.length >= 44) return;
    const yaw = -Math.atan(roadSlopeDerivX(racer.dist));
    const cx = racer.mesh.group.position.x;
    const cy = racer.mesh.group.position.y;
    const cz = racer.mesh.group.position.z;
    const sinY = Math.sin(yaw);
    const cosY = Math.cos(yaw);

    for (let s = 0; s < 2; s++) {
      if (Math.random() > 0.52) continue;
      const slot = acquireFromPool(effectPools.smoke);
      if (!slot) break;
      const latOff = s === 0 ? -(racer.halfW || 1.0) : (racer.halfW || 1.0);
      slot.isSpark = false;
      slot.mesh.material = sharedMats.smokeLight;
      slot.mesh.position.set(
        cx + cosY * latOff + sinY * 1.48,
        cy + 0.28,
        cz - sinY * latOff + cosY * 1.48
      );
      const sc = 0.5 + Math.random() * 0.36;
      slot.mesh.scale.set(sc, sc * 0.72, sc);
      slot.vx = (Math.random() - 0.5) * 3.0 - (racer.latVel * 0.15);
      slot.vy = 1.3 + Math.random() * 1.4;
      slot.vz = cosY * 4 + (Math.random() - 0.5) * 1.8;
      slot.age = 0;
      slot.maxAge = 0.4 + Math.random() * 0.18;
      smokeParticles.push(slot);
    }

    if (Math.random() < 0.42) {
      spawnSkidmark(racer);
    }
    if (racer.driftTime > 0.45 && Math.random() < 0.25) {
      spawnSmokeOrSpark(cx + (racer.driftDir * -0.9), cy + 0.3, cz + 1.4, true, 0xfbbf24);
    }
  }

  function spawnObstacles(distTotal) {
    const count = Math.floor(distTotal / 72);
    const types = ['BOOST', 'CONE', 'BARRIER', 'BOOST', 'BARREL', 'OIL', 'VAN'];
    for (let i = 1; i <= count; i++) {
      const d = 125 + i * 70 + (Math.sin(i * 7.3) * 14);
      if (d > distTotal - 85) break;
      const t = types[(i * 3 + Math.floor(Math.abs(Math.sin(i * 1.9)) * 10)) % types.length];
      const lane = ((i % 5) - 2) * 4.6;
      let mesh = null;
      let hp = 30;
      let radius = 1.35;

      if (t === 'CONE') {
        mesh = new THREE.Mesh(sharedGeos.cone, sharedMats.cone);
        hp = 10;
        radius = 0.95;
      } else if (t === 'BARRIER') {
        const bGrp = new THREE.Group();
        const block = new THREE.Mesh(sharedGeos.barrier, sharedMats.concrete);
        const topStripe = new THREE.Mesh(new THREE.BoxGeometry(3.22, 0.28, 0.94), sharedMats.cone);
        topStripe.position.y = 0.42;
        bGrp.add(block, topStripe);
        mesh = bGrp;
        hp = 42;
        radius = 1.85;
      } else if (t === 'BARREL') {
        mesh = new THREE.Mesh(sharedGeos.barrel, sharedMats.barrel);
        hp = 16;
        radius = 1.25;
      } else if (t === 'OIL') {
        mesh = new THREE.Mesh(sharedGeos.oil, sharedMats.oil);
        hp = 999;
        radius = 1.85;
      } else if (t === 'BOOST') {
        const pGrp = new THREE.Group();
        const pad = new THREE.Mesh(sharedGeos.boost, sharedMats.boost);
        const chev = new THREE.Mesh(new THREE.BoxGeometry(2.2, 0.16, 1.4), sharedMats.boostChevron);
        pGrp.add(pad, chev);
        mesh = pGrp;
        hp = 999;
        radius = 2.4;
      } else {
        const vanGrp = new THREE.Group();
        const vanBody = new THREE.Mesh(sharedGeos.van, sharedMats.van);
        vanBody.position.y = 1.05;
        const vanCab = new THREE.Mesh(new THREE.BoxGeometry(2.15, 0.85, 1.5), sharedMats.glass);
        vanCab.position.set(0, 1.45, -1.65);
        vanGrp.add(vanBody, vanCab);
        mesh = vanGrp;
        hp = 52;
        radius = 2.1;
      }

      const cx = roadCenterX(d) + lane;
      const cy = roadElevationY(d) + (t === 'OIL' || t === 'BOOST' ? 0.08 : (t === 'VAN' ? 0.0 : 0.65));
      mesh.position.set(cx, cy, -d);
      mesh.rotation.y = -Math.atan(roadSlopeDerivX(d));
      mesh.visible = d < 320;
      scene.add(mesh);

      obstacles.push({
        type: t,
        dist: d,
        laneOffset: lane,
        hp: hp,
        radius: radius,
        destroyed: false,
        mesh: mesh,
        vanSpeed: t === 'VAN' ? 18 : 0
      });
    }
  }

  function spawnSixRacers() {
    const playerBody = BODY_SPECS[config.carBodyId] || BODY_SPECS.car_body_interceptor;
    const aiModels = [
      'car_body_viper_green',
      'car_body_raptor_4x4',
      'car_body_blaze_orange',
      'car_body_war_hauler',
      'car_body_apex_gt'
    ];
    const aiNames = ['NitroKiran', 'ViperZayn', 'ApexRafi', 'HaulerNadia', 'TurboSiam'];

    const gridDists = [14, 21, 21, 14, 8, 8];
    const gridLanes = [0, -5.2, 5.2, -5.2, 5.2, 0];

    const accNorm = Math.max(0, Math.min(1, (config.botAccuracy - 25) / 65));
    const baseAiRatio = 0.85 + accNorm * 0.11;

    for (let i = 0; i < 6; i++) {
      const isMe = i === 0;
      const bodyId = isMe ? config.carBodyId : aiModels[(i - 1) % aiModels.length];
      const baseSpec = BODY_SPECS[bodyId] || BODY_SPECS.car_body_interceptor;
      const tierSpread = (i - 3) * 0.014;
      const aiMaxKmh = playerBody.maxKmh * (baseAiRatio + tierSpread);

      const gId = isMe ? config.carGunId : (i % 2 === 0 ? 'car_gun_vulcan' : 'car_gun_none');
      const lId = isMe ? config.carLauncherId : (i === 5 && config.botAccuracy >= 70 ? 'car_launcher_viper' : 'car_launcher_none');

      const mesh = createCarMesh(bodyId, baseSpec.color, gId, lId);
      scene.add(mesh.group);

      racers.push({
        id: isMe ? config.playerId : 'bot_' + i,
        name: isMe ? config.playerName : aiNames[i - 1],
        bodyId: bodyId,
        colorHex: baseSpec.color,
        isPlayer: isMe,
        isRemoteHuman: false,
        dist: gridDists[i],
        laneOffset: gridLanes[i],
        latVel: 0,
        steerAngle: 0,
        speedMs: 0,
        maxSpeedMs: (isMe ? baseSpec.maxKmh : aiMaxKmh) / 3.6,
        accel: isMe ? baseSpec.accel : playerBody.accel * (0.86 + accNorm * 0.11),
        armor: baseSpec.armor,
        handling: baseSpec.handling,
        mass: baseSpec.mass,
        halfW: baseSpec.halfW,
        halfL: baseSpec.halfL,
        hp: isMe ? config.carHpPercent : 100,
        nitro: 100,
        gunCooldown: 0,
        gunCooldownTotal: 0,
        rocketCooldown: 0,
        rocketCooldownTotal: 0,
        gunActiveTimer: 0,
        gunDeploy: 0,
        gunRecoil: 0,
        gunSpinAngle: 0,
        launcherActiveTimer: 0,
        launcherDeploy: 0,
        launcherRecoil: 0,
        suspY: 0,
        suspVel: 0,
        suspPitch: 0,
        spinTimer: 0,
        boostTimer: 0,
        wasNitroActive: false,
        nitroFlareTimer: 0,
        lastNitroBurstTime: 0,
        driftTime: 0,
        driftDir: 0,
        driftSlip: 0,
        driftBoostTimer: 0,
        slipstreamTimer: 0,
        lastSlipToast: 0,
        kills: 0,
        finished: false,
        finishTime: 0,
        gunId: gId,
        launcherId: lId,
        mesh: mesh
      });
    }
  }

  function updateGarageUi() {
    const body = BODY_SPECS[config.carBodyId] || BODY_SPECS.car_body_interceptor;
    const gun = GUN_SPECS[config.carGunId] || GUN_SPECS.NONE;
    const launcher = LAUNCHER_SPECS[config.carLauncherId] || LAUNCHER_SPECS.NONE;

    setText('lobby-player-name', config.playerName);
    setText('lobby-coins-label', '🪙 ' + Math.floor(config.gameCoins));
    setText('slot-car-body', body.name);
    setText('slot-car-gun', gun.name);
    setText('slot-car-launcher', launcher.name);
    setText('slot-hp-text', Math.round(config.carHpPercent) + '% HP');

    const fill = document.getElementById('lobby-hp-fill');
    if (fill) {
      fill.style.width = Math.max(0, Math.min(100, config.carHpPercent)) + '%';
      fill.className = 'hp-bar-inner' + (config.carHpPercent <= 25 ? ' crit' : config.carHpPercent <= 60 ? ' warn' : '');
    }

    const repairBtn = document.getElementById('lobby-repair-btn');
    if (repairBtn) {
      if (config.carHpPercent < 100) {
        const missing = 100 - Math.round(config.carHpPercent);
        const cost = Math.max(5, Math.ceil(missing * 0.35));
        repairBtn.style.display = 'inline-block';
        repairBtn.textContent = '🔧 Repair (' + cost + ' Coins)';
      } else {
        repairBtn.style.display = 'none';
      }
    }

    // Gun & Launcher are NEVER locked — every vehicle carries tactical guns & pods ready to deploy!
    const gunBtn = document.getElementById('btn-fire-gun');
    if (gunBtn) gunBtn.classList.remove('locked');
    const rocketBtn = document.getElementById('btn-fire-rocket');
    if (rocketBtn) rocketBtn.classList.remove('locked');

    renderGarageCatalog();
  }

  function getEl(id) {
    if (!domCache[id]) domCache[id] = document.getElementById(id);
    return domCache[id];
  }

  function setText(id, val) {
    if (textCache[id] === val) return;
    const el = getEl(id);
    if (el) {
      el.textContent = val;
      textCache[id] = val;
    }
  }

  function showToast(msg) {
    const el = document.getElementById('race-event-toast');
    if (!el) return;
    el.textContent = msg;
    el.style.display = 'inline-block';
    if (eventToastTimeout) clearTimeout(eventToastTimeout);
    eventToastTimeout = setTimeout(function () {
      el.style.display = 'none';
    }, 2200);
  }

  function startRace(modeOverride) {
    if (config.carHpPercent <= 0) {
      showToast('⚠️ Car Wrecked! Repair with Coins first!');
      if (window.AndroidRacing && window.AndroidRacing.requestRepairCar) {
        window.AndroidRacing.requestRepairCar();
      }
      return;
    }

    if (modeOverride) config.mode = modeOverride;
    clearSceneEntities();
    resetWeaponCooldownRings();
    spawnObstacles(trackDistanceMeters);
    spawnSixRacers();

    document.getElementById('garage-lobby').style.display = 'none';
    document.getElementById('race-result-modal').style.display = 'none';
    document.getElementById('race-hud').style.display = 'flex';
    updateGarageUi();

    phase = 'COUNTDOWN';
    countdownTimer = 3.2;
    lastCountdownInt = 4;
    if (window.RacingAudio) {
      window.RacingAudio.setEnabled(config.soundOn);
      window.RacingAudio.startEngine();
    }
  }

  function fireGunFromRacer(racer) {
    const spec = GUN_SPECS[racer.gunId] || GUN_SPECS.NONE;
    if (racer.gunCooldown > 0) return;

    const wasRetracted = racer.gunDeploy < 0.35;
    racer.gunActiveTimer = 9.0;
    if (wasRetracted && racer.isPlayer) {
      showToast('⚙️ COMBAT GUN DEPLOYED!');
      if (window.RacingAudio && window.RacingAudio.playWeaponDeploy) window.RacingAudio.playWeaponDeploy();
    }

    racer.gunCooldown = spec.cooldown;
    racer.gunCooldownTotal = spec.cooldown;
    racer.gunRecoil = 0.14;

    if (racer.isPlayer && window.RacingAudio) {
      window.RacingAudio.playGunShot(racer.gunId === 'car_gun_plasma');
    }

    const slot = acquireFromPool(effectPools && effectPools.bullet);
    if (!slot) return;
    slot.mesh.material = racer.gunId === 'car_gun_plasma' ? sharedMats.bulletPlasma : sharedMats.bulletVulcan;
    const d = racer.dist + (racer.halfL || 2.4) + 0.8;
    const x = roadCenterX(d) + racer.laneOffset;
    const y = roadElevationY(d) + 1.55;
    slot.mesh.position.set(x, y, -d);

    projectiles.push({
      kind: 'BULLET',
      ownerId: racer.id,
      dist: d,
      laneOffset: racer.laneOffset,
      speedMs: racer.speedMs + 108,
      damage: spec.damage,
      ttl: 1.35,
      poolSlot: slot,
      mesh: slot.mesh
    });
  }

  function fireRocketFromRacer(racer) {
    const spec = LAUNCHER_SPECS[racer.launcherId] || LAUNCHER_SPECS.NONE;
    if (racer.rocketCooldown > 0) return;

    const wasRetracted = racer.launcherDeploy < 0.35;
    racer.launcherActiveTimer = 9.0;
    if (wasRetracted && racer.isPlayer) {
      showToast('🚀 ROCKET LAUNCHER DEPLOYED!');
      if (window.RacingAudio && window.RacingAudio.playWeaponDeploy) window.RacingAudio.playWeaponDeploy();
    }

    racer.rocketCooldown = spec.cooldown;
    racer.rocketCooldownTotal = spec.cooldown;
    racer.launcherRecoil = 0.22;

    if (racer.isPlayer && window.RacingAudio) {
      window.RacingAudio.playRocketLaunch();
    }
    if (racer.isPlayer) cameraShake = Math.max(cameraShake, 0.28);

    const podSpread = (racer.halfW || 1.0) + 0.35;
    for (let b = 0; b < spec.burst; b++) {
      const slot = acquireFromPool(effectPools && effectPools.rocket);
      if (!slot) break;
      const d = racer.dist + (racer.halfL || 2.4) + 0.7 + b * 1.4;
      const lane = racer.laneOffset + (b % 2 === 0 ? podSpread : -podSpread) * 0.45;
      slot.mesh.position.set(roadCenterX(d) + lane, roadElevationY(d) + 1.4, -d);

      projectiles.push({
        kind: 'ROCKET',
        ownerId: racer.id,
        dist: d,
        laneOffset: lane,
        speedMs: racer.speedMs + 82,
        damage: spec.damage,
        ttl: 2.25,
        poolSlot: slot,
        mesh: slot.mesh
      });
    }
  }

  function spawnExplosion(x, y, z, scale) {
    const slot = acquireFromPool(effectPools && effectPools.explosion);
    if (slot) {
      slot.mesh.position.set(x, y, z);
      slot.mesh.scale.set(1, 1, 1);
      slot.age = 0;
      slot.maxAge = 0.52;
      slot.maxScale = scale || 5.8;
      explosions.push(slot);
    }
    for (let sp = 0; sp < 6; sp++) {
      spawnSmokeOrSpark(x, y + 0.5, z, true, sp % 2 === 0 ? 0xfef08a : 0xf97316);
    }
    spawnCrashDebris(x, y + 0.6, z, 5, 12);
    cameraShake = Math.max(cameraShake, 0.58);
    if (window.RacingAudio) window.RacingAudio.playExplosion();
  }

  function applyDamageToRacer(racer, dmg, attackerId) {
    if (racer.finished || racer.hp <= 0) return;
    const mitigated = dmg / (racer.armor || 1.0);
    racer.hp = Math.max(0, racer.hp - mitigated);
    if (racer.isPlayer) {
      if (dmg >= 4) cameraShake = Math.max(cameraShake, Math.min(0.75, 0.25 + dmg * 0.018));
      reportPlayerHp(false);
      if (racer.hp <= 0) {
        racer.speedMs = 0;
        spawnExplosion(racer.mesh.group.position.x, racer.mesh.group.position.y + 1, racer.mesh.group.position.z, 6.8);
        finishRace(true);
      }
    } else if (racer.hp <= 0) {
      racer.spinTimer = 1.8;
      racer.speedMs *= 0.25;
      racer.hp = 55;
      spawnExplosion(racer.mesh.group.position.x, racer.mesh.group.position.y + 1, racer.mesh.group.position.z, 5.2);
      if (attackerId === config.playerId && racers[0]) {
        racers[0].kills += 1;
        showToast('💥 RIVAL BLASTED! (+1 Takedown)');
      }
    }
  }

  function reportPlayerHp(force) {
    const me = racers[0];
    if (!me) return;
    const now = performance.now();
    if (!force && now - lastHpReportTime < 1500) return;
    lastHpReportTime = now;
    const rounded = Math.round(me.hp);
    config.carHpPercent = rounded;
    if (window.AndroidRacing && window.AndroidRacing.onCarDamaged) {
      window.AndroidRacing.onCarDamaged(rounded);
    }
  }

  function finishRace(wrecked) {
    if (phase === 'FINISHED') return;
    phase = 'FINISHED';
    if (window.RacingAudio) window.RacingAudio.stopEngine();

    const me = racers[0];
    if (me) reportPlayerHp(true);

    const sorted = racers.slice().sort(function (a, b) {
      if (a.finished && b.finished) return a.finishTime - b.finishTime;
      return b.dist - a.dist;
    });
    const myRank = Math.max(1, sorted.findIndex(function (r) { return r.isPlayer; }) + 1);
    const finalHp = me ? Math.round(me.hp) : Math.round(config.carHpPercent);
    const kills = me ? me.kills : 0;
    const score = Math.max(100, (7 - myRank) * 200 + kills * 75 + finalHp * 2);

    setText('res-title', wrecked ? '💥 CAR WRECKED!' : (myRank === 1 ? '🏆 1ST PLACE VICTORY!' : '🏁 RACE FINISHED (P' + myRank + ')'));
    setText(
      'res-sub',
      wrecked
        ? 'Your vehicle hit 0% HP! Repair it with Game Coins to get back on the highway.'
        : ('Rank #' + myRank + ' of 6 • ' + kills + ' Combat Takedowns • ' + finalHp + '% HP Remaining')
    );

    const listEl = document.getElementById('res-standings');
    if (listEl) {
      listEl.innerHTML = '';
      sorted.forEach(function (r, idx) {
        const row = document.createElement('div');
        row.className = 'standing-row' + (r.isPlayer ? ' me' : '');
        row.innerHTML = '<span>#' + (idx + 1) + ' ' + r.name + '</span><span>' + Math.min(trackDistanceMeters, Math.round(r.dist)) + 'm • 💥' + r.kills + '</span>';
        listEl.appendChild(row);
      });
    }

    const repairBtn = document.getElementById('res-repair-btn');
    if (repairBtn) {
      if (finalHp < 100) {
        const cost = Math.max(5, Math.ceil((100 - finalHp) * 0.35));
        repairBtn.style.display = 'inline-block';
        repairBtn.textContent = '🔧 Repair (' + cost + ' Coins)';
      } else {
        repairBtn.style.display = 'none';
      }
    }

    document.getElementById('race-hud').style.display = 'none';
    setOverlayActive('critical-damage-overlay', false);
    setOverlayActive('nitro-speed-overlay', false);
    setOverlayActive('hud-hp-box', false, 'crit-pulse');
    setOverlayActive('btn-nitro', false, 'boosting');
    setOverlayActive('btn-nitro', false, 'igniting');
    setOverlayActive('hud-drift-pill', false);
    resetWeaponCooldownRings();
    if (window.NitroParticleSystem) window.NitroParticleSystem.clear();
    document.getElementById('race-result-modal').style.display = 'flex';

    if (window.AndroidRacing && window.AndroidRacing.onMatchFinished) {
      window.AndroidRacing.onMatchFinished(config.mode, wrecked ? 6 : myRank, kills, finalHp, score);
    }
  }

  function setOverlayActive(id, isActive, clsName) {
    const el = document.getElementById(id);
    if (el) el.classList.toggle(clsName || 'active', !!isActive);
  }

  let bumpFxTime = 0;
  function stepSimulation(dt) {
    if (phase === 'LOBBY') {
      // Live 3D Pit Garage Showroom Turntable
      garagePreviewState.spinAngle += dt * 0.52;
      const gTarget = garagePreviewState.gunOpen ? 1 : 0;
      const lTarget = garagePreviewState.launcherOpen ? 1 : 0;
      garagePreviewState.gunDeploy += (gTarget - garagePreviewState.gunDeploy) * Math.min(1, 9.0 * dt);
      garagePreviewState.launcherDeploy += (lTarget - garagePreviewState.launcherDeploy) * Math.min(1, 9.0 * dt);

      if (garagePreviewRig && garagePreviewRig.root) {
        garagePreviewRig.root.rotation.y = garagePreviewState.spinAngle;
        applyWeaponRigPose(
          garagePreviewRig,
          garagePreviewState.gunDeploy,
          garagePreviewState.launcherDeploy,
          garagePreviewState.gunOpen ? performance.now() * 0.012 : 0,
          0, 0
        );
      }

      driftCamRoll = 0;
      driftCamLatOffset = 0;
      driftCamYawLead = 0;
      const gSpec = BODY_SPECS[garagePreviewBodyId] || BODY_SPECS.car_body_interceptor;
      const gHalfL = gSpec.halfL || 2.4;
      const gCamZ = 4.4 + gHalfL * 1.95;
      const gCamY = 501.75 + gHalfL * 0.48;
      camera.up.set(0, 1, 0);
      camera.fov = 48;
      camera.updateProjectionMatrix();
      camera.position.set(0, gCamY, gCamZ);
      camera.lookAt(0, 501.05, 0);
      return;
    }

    if (phase === 'COUNTDOWN') {
      countdownTimer -= dt;
      const cInt = Math.ceil(countdownTimer);
      const cdEl = document.getElementById('race-countdown');
      if (cInt !== lastCountdownInt) {
        lastCountdownInt = cInt;
        if (window.RacingAudio) window.RacingAudio.playBeep(cInt <= 0);
      }
      if (countdownTimer <= 0) {
        phase = 'RACING';
        if (cdEl) cdEl.textContent = '';
        showToast('🔥 GO! AUTO-GAS ENGAGED!');
      } else if (cdEl) {
        cdEl.textContent = cInt > 0 ? String(cInt) : 'GO!';
      }
      updateRoadMeshes(racers[0] ? racers[0].dist : 0);
      updateRacerTransforms(dt, 0);
      updateCamera(dt);
      if (racers[0]) updateRaceHud(racers[0]);
      return;
    }

    if (phase !== 'RACING') return;

    const raceElapsed = performance.now() * 0.001;

    // 1. Racers Vehicle Physics + Hydraulic Weapon Deployment
    racers.forEach(function (r, idx) {
      if (r.gunCooldown > 0) r.gunCooldown = Math.max(0, r.gunCooldown - dt);
      if (r.rocketCooldown > 0) r.rocketCooldown = Math.max(0, r.rocketCooldown - dt);
      if (r.spinTimer > 0) r.spinTimer -= dt;
      if (r.boostTimer > 0) r.boostTimer -= dt;
      if (r.nitroFlareTimer > 0) r.nitroFlareTimer = Math.max(0, r.nitroFlareTimer - dt);
      if (r.driftBoostTimer > 0) r.driftBoostTimer -= dt;

      // Smooth weapon deployment & recoil decay
      if (r.gunActiveTimer > 0) r.gunActiveTimer = Math.max(0, r.gunActiveTimer - dt);
      if (r.launcherActiveTimer > 0) r.launcherActiveTimer = Math.max(0, r.launcherActiveTimer - dt);
      const targetGunDeploy = r.gunActiveTimer > 0 ? 1 : 0;
      const targetLauncherDeploy = r.launcherActiveTimer > 0 ? 1 : 0;
      r.gunDeploy += (targetGunDeploy - r.gunDeploy) * Math.min(1, 8.5 * dt);
      r.launcherDeploy += (targetLauncherDeploy - r.launcherDeploy) * Math.min(1, 8.5 * dt);
      r.gunRecoil = Math.max(0, (r.gunRecoil || 0) - dt * 1.4);
      r.launcherRecoil = Math.max(0, (r.launcherRecoil || 0) - dt * 1.2);
      if (r.gunDeploy > 0.5 && (r.gunRecoil > 0.01 || (r.isPlayer && input.fireGun))) {
        r.gunSpinAngle += dt * 24;
      }

      r.prevDist = r.dist;
      if (r.finished) {
        r.speedMs = Math.max(0, r.speedMs - 25 * dt);
        r.dist += r.speedMs * dt;
        return;
      }

      let steerDir = 0;
      let braking = false;
      let usingNitro = false;

      if (r.isPlayer) {
        steerDir = (input.left ? -1 : 0) + (input.right ? 1 : 0);
        braking = input.brake;
        usingNitro = input.nitro && r.nitro > 4;
        if (input.fireGun) fireGunFromRacer(r);
        if (input.fireRocket) fireRocketFromRacer(r);
      } else if (!r.isRemoteHuman) {
        const aiFactor = Math.max(0.4, Math.min(1.05, config.botAccuracy / 90));
        let desiredLane = ((idx % 5) - 2) * 4.2 + Math.sin(raceElapsed * 0.7 + idx) * 2.2;
        for (let k = 0; k < obstacles.length; k++) {
          const ob = obstacles[k];
          if (!ob.destroyed && ob.type !== 'BOOST' && ob.dist > r.dist && ob.dist - r.dist < 40) {
            if (Math.abs(ob.laneOffset - r.laneOffset) < 3.4) {
              desiredLane = ob.laneOffset > 0 ? -6.5 : 6.5;
              break;
            }
          }
        }
        const diff = desiredLane - r.laneOffset;
        steerDir = Math.max(-1, Math.min(1, diff * 0.45));
        usingNitro = aiFactor > 0.75 && r.nitro > 35 && Math.sin(raceElapsed + idx) > 0.85;
        if (racers[0] && Math.abs(racers[0].dist - r.dist) < 42 && Math.random() < 0.015 * aiFactor) {
          fireGunFromRacer(r);
        }
      }

      if (r.spinTimer > 0) {
        steerDir = Math.sin(r.spinTimer * 18);
      }
      r.steerAngle += (steerDir * 0.38 - (r.steerAngle || 0)) * Math.min(1, 14 * dt);

      // High-Speed Drift Mechanic
      const speedKmhNow = r.speedMs * 3.6;
      const isSteeringHard = Math.abs(steerDir) > 0.55 && !braking && r.spinTimer <= 0;
      if (isSteeringHard && speedKmhNow >= 140) {
        if (r.driftDir !== 0 && Math.sign(steerDir) !== Math.sign(r.driftDir) && r.driftTime >= 0.45) {
          r.driftBoostTimer = Math.min(1.45, 0.55 + r.driftTime * 0.45);
          r.nitro = Math.min(100, r.nitro + Math.min(18, Math.round(r.driftTime * 10)));
          r.driftTime = 0;
          if (r.isPlayer) {
            showToast('⚡ DRIFT BOOST!');
            if (window.RacingAudio) window.RacingAudio.playDriftBoost();
          }
        }
        r.driftDir = Math.sign(steerDir);
        r.driftTime += dt;
        r.driftSlip += ((steerDir * 0.28) - r.driftSlip) * Math.min(1, 8.5 * dt);
        if (r.mesh) spawnTireSmoke(r);
      } else {
        if (r.driftTime >= 0.45 && r.spinTimer <= 0 && !braking) {
          r.driftBoostTimer = Math.min(1.45, 0.55 + r.driftTime * 0.45);
          r.nitro = Math.min(100, r.nitro + Math.min(18, Math.round(r.driftTime * 10)));
          if (r.isPlayer) {
            showToast('⚡ DRIFT BOOST!');
            if (window.RacingAudio) window.RacingAudio.playDriftBoost();
          }
        }
        r.driftTime = 0;
        r.driftDir = 0;
        r.driftSlip += (0 - r.driftSlip) * Math.min(1, 10 * dt);
      }

      // Slipstream Drafting
      let isDrafting = false;
      if (r.isPlayer && !braking && r.spinTimer <= 0) {
        for (let otherIdx = 1; otherIdx < racers.length; otherIdx++) {
          const rival = racers[otherIdx];
          const gap = rival.dist - r.dist;
          if (gap > 5 && gap < 34 && Math.abs(rival.laneOffset - r.laneOffset) < 3.1) {
            isDrafting = true;
            break;
          }
        }
        if (isDrafting) {
          r.slipstreamTimer = Math.min(2.0, (r.slipstreamTimer || 0) + dt);
          if (r.slipstreamTimer > 0.35 && raceElapsed - (r.lastSlipToast || 0) > 4.2) {
            r.lastSlipToast = raceElapsed;
            showToast('💨 SLIPSTREAM DRAFT! +SPEED');
          }
        } else {
          r.slipstreamTimer = Math.max(0, (r.slipstreamTimer || 0) - dt * 2.5);
        }
      }

      // Authentic Longitudinal Physics (Aero Drag + Hill Slope Gravity + Torque Curve)
      const slopeY = roadSlopeDerivY(r.dist);
      const slopeGravity = -9.81 * slopeY;
      const curveDrag = Math.abs(roadSlopeDerivX(r.dist)) * 5.2;
      const hasNitroBoost = usingNitro || r.boostTimer > 0;
      const hasDriftBoost = r.driftBoostTimer > 0;
      const hasSlipstream = r.isPlayer && (r.slipstreamTimer || 0) > 0.25;
      let speedMult = hasNitroBoost ? 1.30 : (hasDriftBoost ? 1.18 : 1.0);
      if (hasSlipstream) speedMult += 0.11;

      if (!r.isPlayer && !r.isRemoteHuman && racers[0]) {
        const leadGap = r.dist - racers[0].dist;
        if (leadGap > 42) speedMult *= 0.86;
        else if (leadGap < -85) speedMult *= 1.05;
      }

      const topSpeed = (r.maxSpeedMs * speedMult) - curveDrag;
      if (braking) {
        r.speedMs = Math.max(10, r.speedMs - 62 * dt);
        r.suspPitch += (-0.045 - r.suspPitch) * Math.min(1, 10 * dt);
        if (speedKmhNow > 120 && r.mesh && Math.random() < 0.35) spawnTireSmoke(r);
      } else if (r.spinTimer > 0) {
        r.speedMs = Math.max(14, r.speedMs - 24 * dt);
        r.suspPitch += (0 - r.suspPitch) * Math.min(1, 6 * dt);
      } else {
        const accelFactor = hasNitroBoost ? 1.68 : (hasDriftBoost ? 1.38 : (hasSlipstream ? 1.22 : 1.0));
        const speedRatio = Math.min(1, r.speedMs / Math.max(1, topSpeed));
        const torqueFalloff = 1.15 - 0.42 * speedRatio * speedRatio;
        if (r.speedMs < topSpeed) {
          r.speedMs = Math.min(topSpeed, r.speedMs + (r.accel * accelFactor * torqueFalloff + slopeGravity) * dt);
        } else {
          r.speedMs = Math.max(topSpeed, r.speedMs - 14 * dt);
        }
        const targetPitch = hasNitroBoost ? 0.036 : 0.008;
        r.suspPitch += (targetPitch - r.suspPitch) * Math.min(1, 7 * dt);
      }

      if (usingNitro) {
        r.nitro = Math.max(0, r.nitro - 21 * dt);
      } else {
        r.nitro = Math.min(100, r.nitro + (hasSlipstream ? 18 : 11.5) * dt);
      }

      // Lateral Cornering & Centrifugal Force Physics
      const driftCornerMult = r.driftTime > 0.12 ? 1.22 : 1.0;
      const centrifugalPull = (r.speedMs * r.speedMs * roadCurvatureX(r.dist)) * 0.28;
      const targetLatVel = (steerDir * 16.2 * r.handling * driftCornerMult) - centrifugalPull;
      r.latVel += (targetLatVel - r.latVel) * Math.min(1, 10.2 * dt);
      r.laneOffset += r.latVel * dt;

      // Damped vertical suspension spring
      r.suspVel += (-r.suspY * 48 - r.suspVel * 8.5) * dt;
      r.suspY += r.suspVel * dt;

      // Guardrail Crash & Deflection Physics (speed & angle scaled)
      const wallLim = ROAD_HALF_WIDTH - (r.halfW || 1.05);
      if (Math.abs(r.laneOffset) > wallLim) {
        const wallSign = Math.sign(r.laneOffset);
        const impactLat = Math.abs(r.latVel);
        r.laneOffset = wallSign * wallLim;
        r.latVel = -wallSign * Math.max(2.5, impactLat * 0.42);
        const scrub = Math.min(0.28, 0.03 + impactLat * 0.015);
        r.speedMs *= (1 - scrub);
        r.suspVel -= 1.4;
        if (r.mesh && Math.random() < 0.75) {
          spawnSmokeOrSpark(r.mesh.group.position.x + wallSign * (r.halfW || 1.0), r.mesh.group.position.y + 0.55, r.mesh.group.position.z, true, 0xfbbf24);
        }
        if (impactLat > 6.5) {
          if (r.isPlayer && window.RacingAudio && window.RacingAudio.playCrash) {
            window.RacingAudio.playCrash(Math.min(1, impactLat / 18));
          }
          if (r.isPlayer) applyDamageToRacer(r, Math.min(14, impactLat * 0.75), null);
        } else if (r.isPlayer) {
          applyDamageToRacer(r, 1.5 * dt * 10, null);
        }
      }

      r.dist += r.speedMs * dt;
      const isNitroActive = hasNitroBoost || hasDriftBoost;
      r.isBoosting = isNitroActive;
      if (isNitroActive && !r.wasNitroActive) {
        triggerNitroIgnition(r);
      }
      r.wasNitroActive = isNitroActive;

      if (r.mesh) {
        if (r.mesh.flameL) r.mesh.flameL.visible = isNitroActive;
        if (r.mesh.flameR) r.mesh.flameR.visible = isNitroActive;
        if (isNitroActive && r.mesh.flameL && r.mesh.flameR) {
          const flareBoost = r.nitroFlareTimer > 0 ? 1.75 : 1.0;
          const flickerLen = (0.9 + Math.random() * 0.65) * flareBoost;
          const flickerRad = (0.85 + Math.random() * 0.35) * (r.nitroFlareTimer > 0 ? 1.3 : 1.0);
          r.mesh.flameL.scale.set(flickerRad, flickerRad, flickerLen);
          r.mesh.flameR.scale.set(flickerRad, flickerRad, flickerLen);
          spawnNitroTrail(r);
        }
        if (r.hp < 55 && Math.random() < (r.hp < 30 ? 0.45 : 0.2)) {
          spawnSmokeOrSpark(
            r.mesh.group.position.x,
            r.mesh.group.position.y + 1.05,
            r.mesh.group.position.z - 0.8,
            r.hp < 30 && Math.random() < 0.35,
            r.hp < 30 && Math.random() < 0.35 ? 0xf97316 : 0x475569
          );
        }
      }

      if (r.dist >= trackDistanceMeters) {
        r.finished = true;
        r.finishTime = performance.now();
        if (r.isPlayer) {
          finishRace(false);
        }
      }
    });

    // 2. Obstacles & Realistic Obstacle Crashes (with debris + mass resistance!)
    const pDistNow = racers[0] ? racers[0].dist : 0;
    for (let i = 0; i < obstacles.length; i++) {
      const ob = obstacles[i];
      if (ob.destroyed) continue;
      const inView = ob.dist >= pDistNow - 24 && ob.dist <= pDistNow + 310;
      if (ob.mesh.visible !== inView) ob.mesh.visible = inView;
      if (ob.vanSpeed > 0 && ob.dist >= pDistNow - 60 && ob.dist <= pDistNow + 330) {
        ob.dist += ob.vanSpeed * dt;
        const vy = roadElevationY(ob.dist);
        const vx = roadCenterX(ob.dist) + ob.laneOffset;
        ob.mesh.position.set(vx, vy, -ob.dist);
        ob.mesh.rotation.y = -Math.atan(roadSlopeDerivX(ob.dist));
      }

      if (!inView) continue;
      for (let rIdx = 0; rIdx < racers.length; rIdx++) {
        const r = racers[rIdx];
        const rPrev = (typeof r.prevDist === 'number') ? r.prevDist : r.dist;
        const hitLen = (r.halfL || 2.3) + 0.5;
        const sweptHit = ob.dist >= Math.min(rPrev, r.dist) - hitLen && ob.dist <= Math.max(rPrev, r.dist) + hitLen;
        if (sweptHit && Math.abs(r.laneOffset - ob.laneOffset) < ob.radius + (r.halfW || 1.0) * 0.85) {
          if (ob.type === 'BOOST') {
            if (!ob.usedBy) ob.usedBy = {};
            if (ob.usedBy[r.id]) continue;
            ob.usedBy[r.id] = true;
            r.boostTimer = 1.6;
            r.nitro = Math.min(100, r.nitro + 32);
            if (r.isPlayer) showToast('⚡ NITRO PAD!');
          } else if (ob.type === 'OIL') {
            if (r.spinTimer <= 0) {
              r.spinTimer = 1.05;
              r.speedMs *= 0.74;
              if (r.isPlayer) showToast('🛢️ OIL SLICK! Watch traction!');
            }
          } else {
            ob.destroyed = true;
            ob.mesh.visible = false;
            // Heavy trucks & bulldozers plow through barriers/vans with far less speed loss!
            const massFactor = Math.max(0.28, Math.min(1.0, 1800 / (r.mass || 1600)));
            const baseSlow = ob.type === 'CONE' ? 0.08 : ob.type === 'BARRIER' ? 0.36 : 0.44;
            r.speedMs *= (1 - baseSlow * massFactor);
            r.suspPitch = -0.06 * massFactor;
            r.suspVel -= 2.4 * massFactor;

            const baseDmg = ob.type === 'CONE' ? 3 : ob.type === 'BARREL' ? 24 : ob.type === 'VAN' ? 20 : 16;
            spawnCrashDebris(ob.mesh.position.x, ob.mesh.position.y + 0.7, ob.mesh.position.z, ob.type === 'CONE' ? 2 : 6, r.speedMs);
            if (ob.type === 'BARREL') {
              spawnExplosion(ob.mesh.position.x, ob.mesh.position.y + 1, ob.mesh.position.z, 5.5);
            } else if (r.isPlayer && window.RacingAudio && window.RacingAudio.playCrash) {
              window.RacingAudio.playCrash(ob.type === 'CONE' ? 0.35 : 0.85);
            }
            applyDamageToRacer(r, baseDmg, null);
          }
        }
      }
    }

    // 3. Momentum-Based Mass-Weighted Car-to-Car Crash Physics
    for (let i = 0; i < racers.length; i++) {
      for (let j = i + 1; j < racers.length; j++) {
        const a = racers[i];
        const b = racers[j];
        const minLen = (a.halfL || 2.3) + (b.halfL || 2.3) * 0.9;
        const minWid = (a.halfW || 1.0) + (b.halfW || 1.0);
        const dz = a.dist - b.dist;
        const dx = a.laneOffset - b.laneOffset;

        if (Math.abs(dz) < minLen && Math.abs(dx) < minWid) {
          const ma = a.mass || 1600;
          const mb = b.mass || 1600;
          const invMa = 1 / ma;
          const invMb = 1 / mb;
          const invSum = invMa + invMb;

          const penX = minWid - Math.abs(dx);
          const penZ = minLen - Math.abs(dz);
          const isRearEnd = penZ < penX * 1.35 && Math.abs(dz) > 1.2;

          if (isRearEnd) {
            // Front-to-rear shunt: transfer forward momentum weighted by mass!
            const rear = dz < 0 ? a : b;
            const front = dz < 0 ? b : a;
            const relV = Math.max(0, rear.speedMs - front.speedMs);
            const e = 0.45;
            const jImp = ((1 + e) * relV) / invSum;
            rear.speedMs = Math.max(8, rear.speedMs - jImp / (rear.mass || 1600));
            front.speedMs += jImp / (front.mass || 1600);

            // Separate cleanly along track
            const push = Math.min(0.85, penZ * 0.55);
            rear.dist -= push * 0.5;
            front.dist += push * 0.5;

            if (relV > 6) {
              rear.suspPitch = -0.055;
              front.suspPitch = 0.045;
              const crashDmg = Math.min(22, relV * 0.65);
              applyDamageToRacer(rear, crashDmg, front.id);
              applyDamageToRacer(front, crashDmg * 0.65, rear.id);
              if (rear.mesh) {
                spawnCrashDebris(rear.mesh.group.position.x, rear.mesh.group.position.y + 0.7, rear.mesh.group.position.z - (rear.halfL || 2), 4, rear.speedMs);
                spawnSmokeOrSpark(rear.mesh.group.position.x, rear.mesh.group.position.y + 0.7, rear.mesh.group.position.z - (rear.halfL || 2), true, 0xfbbf24);
              }
              if ((a.isPlayer || b.isPlayer) && window.RacingAudio && window.RacingAudio.playCrash) {
                window.RacingAudio.playCrash(Math.min(1, relV / 22));
              }
            }
          } else {
            // Side-to-side slam / pit maneuver!
            const dir = dx === 0 ? (Math.random() < 0.5 ? -1 : 1) : Math.sign(dx);
            const corr = Math.min(penX * 0.5, 0.75);
            a.laneOffset += dir * corr * (invMa / invSum) * 2;
            b.laneOffset -= dir * corr * (invMb / invSum) * 2;

            const relLat = (a.latVel - b.latVel) * dir;
            if (relLat < 0) {
              const e = 0.52;
              const jLat = (-(1 + e) * relLat) / invSum;
              a.latVel += dir * jLat * invMa;
              b.latVel -= dir * jLat * invMb;
              // Heavy slam spin risk on lighter vehicle!
              const impactSpeed = Math.abs(relLat);
              if (impactSpeed > 9.5) {
                if (ma < mb * 0.75) a.spinTimer = Math.max(a.spinTimer, 0.75);
                if (mb < ma * 0.75) b.spinTimer = Math.max(b.spinTimer, 0.75);
                applyDamageToRacer(a, Math.min(16, impactSpeed * 0.6 * (mb / ma)), b.id);
                applyDamageToRacer(b, Math.min(16, impactSpeed * 0.6 * (ma / mb)), a.id);
              }
            } else {
              a.latVel += dir * 3.5 * (invMa / invSum);
              b.latVel -= dir * 3.5 * (invMb / invSum);
            }

            const limA = ROAD_HALF_WIDTH - (a.halfW || 1.05);
            const limB = ROAD_HALF_WIDTH - (b.halfW || 1.05);
            a.laneOffset = Math.max(-limA, Math.min(limA, a.laneOffset));
            b.laneOffset = Math.max(-limB, Math.min(limB, b.laneOffset));

            const now = performance.now();
            if ((a.isPlayer || b.isPlayer) && now - (bumpFxTime || 0) > 280) {
              bumpFxTime = now;
              const pc = a.isPlayer ? a : b;
              if (pc.mesh) {
                spawnSmokeOrSpark(pc.mesh.group.position.x - dir * (pc.halfW || 1.0), pc.mesh.group.position.y + 0.65, pc.mesh.group.position.z, true, 0xfbbf24);
                spawnCrashDebris(pc.mesh.group.position.x - dir * (pc.halfW || 1.0), pc.mesh.group.position.y + 0.65, pc.mesh.group.position.z, 3, pc.speedMs);
              }
              if (window.RacingAudio && window.RacingAudio.playCrash) window.RacingAudio.playCrash(0.6);
              if (navigator.vibrate) { try { navigator.vibrate(35); } catch (_) {} }
            }
          }
        }
      }
    }

    // 4. Projectiles update & hit detection
    for (let i = projectiles.length - 1; i >= 0; i--) {
      const p = projectiles[i];
      p.ttl -= dt;
      const pPrevDist = p.dist;
      p.dist += p.speedMs * dt;
      const pMin = Math.min(pPrevDist, p.dist), pMax = Math.max(pPrevDist, p.dist);
      p.mesh.position.set(roadCenterX(p.dist) + p.laneOffset, roadElevationY(p.dist) + 1.45, -p.dist);
      if (p.kind === 'ROCKET' && Math.random() < 0.72) {
        spawnSmokeOrSpark(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z + 0.8, false, 0xfdba74);
      }

      let hit = false;
      for (let k = 0; k < obstacles.length; k++) {
        const ob = obstacles[k];
        if (!ob.destroyed && ob.type !== 'OIL' && ob.type !== 'BOOST') {
          if (ob.dist >= pMin - 2.8 && ob.dist <= pMax + 2.8 && Math.abs(p.laneOffset - ob.laneOffset) < ob.radius + 0.9) {
            hit = true;
            ob.hp -= p.damage;
            spawnSmokeOrSpark(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, true, 0xfef08a);
            if (ob.hp <= 0 || p.kind === 'ROCKET') {
              ob.destroyed = true;
              ob.mesh.visible = false;
              spawnCrashDebris(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, 5, 10);
              if (ob.type === 'BARREL' || p.kind === 'ROCKET') {
                spawnExplosion(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, 5.8);
              }
            }
            break;
          }
        }
      }

      if (!hit) {
        for (let rIdx = 0; rIdx < racers.length; rIdx++) {
          const r = racers[rIdx];
          if (r.id === p.ownerId) continue;
          const hitRadius = p.kind === 'ROCKET' ? (r.halfW || 1.2) + 2.0 : (r.halfW || 1.2) + 0.85;
          const hitLen = (r.halfL || 2.4) + 1.2;
          if (r.dist >= pMin - hitLen && r.dist <= pMax + hitLen && Math.abs(p.laneOffset - r.laneOffset) < hitRadius) {
            hit = true;
            spawnSmokeOrSpark(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, true, 0xf97316);
            if (p.kind === 'ROCKET') {
              spawnExplosion(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, 6.4);
              racers.forEach(function (other) {
                if (other.id !== p.ownerId && Math.abs(other.dist - r.dist) < 11 && Math.abs(other.laneOffset - r.laneOffset) < 6.5) {
                  applyDamageToRacer(other, p.damage, p.ownerId);
                }
              });
            } else {
              applyDamageToRacer(r, p.damage, p.ownerId);
            }
            break;
          }
        }
      }

      if (hit || p.ttl <= 0) {
        if (p.poolSlot) {
          p.poolSlot.inUse = false;
          p.poolSlot.mesh.visible = false;
        }
        projectiles.splice(i, 1);
      }
    }

    // 5. Update Pooled Explosions, Nitro, Smoke & Flying Crash Debris
    for (let i = explosions.length - 1; i >= 0; i--) {
      const ex = explosions[i];
      ex.age += dt;
      const t = ex.age / ex.maxAge;
      const sc = 1 + t * ex.maxScale;
      ex.mesh.scale.set(sc, sc, sc);
      if (ex.age >= ex.maxAge) {
        ex.inUse = false;
        ex.mesh.visible = false;
        explosions.splice(i, 1);
      }
    }

    for (let i = nitroParticles.length - 1; i >= 0; i--) {
      const np = nitroParticles[i];
      np.age += dt;
      const t = np.age / np.maxAge;
      np.mesh.position.x += np.vx * dt;
      np.mesh.position.y += np.vy * dt;
      np.mesh.position.z += np.vz * dt;
      const sc = 1 + t * 1.45;
      np.mesh.scale.set(Math.max(0.2, 1 - t * 0.72), Math.max(0.2, 1 - t * 0.72), sc);
      if (np.age >= np.maxAge) {
        np.inUse = false;
        np.mesh.visible = false;
        nitroParticles.splice(i, 1);
      }
    }

    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.update(dt);
    }

    for (let i = smokeParticles.length - 1; i >= 0; i--) {
      const sp = smokeParticles[i];
      sp.age += dt;
      const t = sp.age / sp.maxAge;
      sp.mesh.position.x += sp.vx * dt;
      sp.mesh.position.y += sp.vy * dt;
      sp.mesh.position.z += sp.vz * dt;
      if (!sp.isSpark) {
        const sc = (0.65 + t * 1.8) * Math.max(0.15, 1 - t * 0.65);
        sp.mesh.scale.set(sc, sc, sc);
      } else {
        const sc = Math.max(0.15, 1 - t);
        sp.mesh.scale.set(sc, sc, sc);
      }
      if (sp.age >= sp.maxAge) {
        sp.inUse = false;
        sp.mesh.visible = false;
        smokeParticles.splice(i, 1);
      }
    }

    for (let i = debrisPieces.length - 1; i >= 0; i--) {
      const db = debrisPieces[i];
      db.age += dt;
      db.vy -= 18.5 * dt;
      db.mesh.position.x += db.vx * dt;
      db.mesh.position.y += db.vy * dt;
      db.mesh.position.z += db.vz * dt;
      db.mesh.rotation.x += db.rx * dt;
      db.mesh.rotation.y += db.ry * dt;
      db.mesh.rotation.z += db.rz * dt;
      if (db.mesh.position.y < 0.15) {
        db.mesh.position.y = 0.15;
        db.vy = Math.abs(db.vy) * 0.42;
        db.vx *= 0.75;
        db.vz *= 0.75;
      }
      if (db.age >= db.maxAge) {
        db.inUse = false;
        db.mesh.visible = false;
        debrisPieces.splice(i, 1);
      }
    }

    // 6. World Road Segments, Transforms, Camera & HUD
    const me = racers[0];
    if (me) {
      updateRoadMeshes(me.dist);
      updateRacerTransforms(dt, me.speedMs);
      updateCamera(dt);
      updateRaceHud(me);
      if (window.RacingAudio) {
        window.RacingAudio.updateEngineRpm(me.speedMs * 3.6, input.nitro || me.boostTimer > 0);
      }

      if ((config.mode === 'ONLINE' || config.mode === 'BLUETOOTH' || config.mode === 'TOURNAMENT') && performance.now() - lastNetworkSyncTime > 120) {
        lastNetworkSyncTime = performance.now();
        if (window.RacingBridge) {
          window.RacingBridge.broadcastState(config.mode, {
            id: config.playerId,
            name: config.playerName,
            dist: Math.round(me.dist * 10) / 10,
            lane: Math.round(me.laneOffset * 10) / 10,
            hp: Math.round(me.hp)
          });
        }
      }
    }
  }

  function updateRoadMeshes(playerDist) {
    const startSeg = Math.floor((playerDist - 40) / SEG_LEN);
    for (let i = 0; i < VISIBLE_SEGMENTS; i++) {
      const segIdx = startSeg + i;
      const d = segIdx * SEG_LEN;
      const seg = roadSegments[i];
      seg.position.set(roadCenterX(d), roadElevationY(d), -d);
      seg.rotation.y = -Math.atan(roadSlopeDerivX(d));
      seg.rotation.x = Math.atan(roadSlopeDerivY(d));
    }

    if (finishArchGroup) {
      finishArchGroup.position.set(roadCenterX(trackDistanceMeters), roadElevationY(trackDistanceMeters), -trackDistanceMeters);
      finishArchGroup.rotation.y = -Math.atan(roadSlopeDerivX(trackDistanceMeters));
    }

    if (horizonSunGroup) {
      const hd = playerDist + 340;
      horizonSunGroup.position.set(roadCenterX(hd), roadElevationY(hd) + 34, -hd);
    }
  }

  function updateRacerTransforms(dt, playerSpeed) {
    racers.forEach(function (r) {
      const cx = roadCenterX(r.dist) + r.laneOffset;
      const cy = roadElevationY(r.dist) + (r.suspY || 0);
      const yaw = -Math.atan(roadSlopeDerivX(r.dist));
      const pitch = Math.atan(roadSlopeDerivY(r.dist));

      r.mesh.group.position.set(cx, cy, -r.dist);
      r.mesh.group.rotation.y = yaw + (r.spinTimer > 0 ? r.spinTimer * 9 : (-r.latVel * 0.018 - (r.driftSlip || 0)));
      r.mesh.group.rotation.x = pitch + (r.suspPitch || 0);

      // Suspension body roll & drift chassis lean
      r.mesh.chassis.rotation.z = -(r.latVel * 0.012 + (r.driftSlip || 0) * 0.16);

      // Spin all wheels proportionally to forward speed & turn front wheels
      const wheelRotDelta = (r.speedMs * dt) / 0.42;
      r.mesh.wheels.forEach(function (w) {
        w.rotation.x -= wheelRotDelta;
      });
      if (r.mesh.frontWheels) {
        r.mesh.frontWheels.forEach(function (fw) {
          fw.rotation.y = -(r.steerAngle || 0) * 0.55;
        });
      }

      // Animate Blender combat weapon bays (Hatches, Turret, Barrels, Rocket Pods)
      if (r.mesh.rig) {
        applyWeaponRigPose(r.mesh.rig, r.gunDeploy || 0, r.launcherDeploy || 0, r.gunSpinAngle || 0, r.gunRecoil || 0, r.launcherRecoil || 0);
      }
    });
  }

  function updateCamera(dt) {
    const me = racers[0];
    if (!me) return;
    const camMode = CAM_MODES[camIndex];
    const carX = me.mesh.group.position.x;
    const carY = me.mesh.group.position.y;
    const carZ = me.mesh.group.position.z;
    const yaw = -Math.atan(roadSlopeDerivX(me.dist));

    const rawSlip = me.driftSlip || 0;
    const absDrift = Math.min(1, Math.abs(rawSlip) / 0.28);
    const isActivelyDrifting = phase === 'RACING' && (me.driftTime > 0.05 || absDrift > 0.08);
    const driftSign = me.driftDir !== 0 ? me.driftDir : Math.sign(rawSlip);
    const speedRatio = Math.min(1, (me.speedMs * 3.6) / 240);

    const maxRollByMode = camMode === 'CHASE' ? 0.108 : (camMode === 'DRONE' ? 0.055 : 0.078);
    const subtleCornerBank = -me.latVel * 0.0011 * speedRatio;
    const targetDriftRoll = isActivelyDrifting
      ? (-driftSign * absDrift * maxRollByMode) + subtleCornerBank
      : subtleCornerBank;
    const targetLatOffset = (isActivelyDrifting && (camMode === 'CHASE' || camMode === 'DRONE'))
      ? (-driftSign * absDrift * (camMode === 'CHASE' ? 1.85 : 1.15))
      : 0;
    const targetYawLead = isActivelyDrifting
      ? (driftSign * absDrift * (camMode === 'CHASE' ? 2.4 : 1.4))
      : 0;

    const rollBlend = Math.min(1, (isActivelyDrifting ? 7.8 : 5.4) * dt);
    const offsetBlend = Math.min(1, (isActivelyDrifting ? 6.5 : 4.8) * dt);
    driftCamRoll += (targetDriftRoll - driftCamRoll) * rollBlend;
    driftCamLatOffset += (targetLatOffset - driftCamLatOffset) * offsetBlend;
    driftCamYawLead += (targetYawLead - driftCamYawLead) * offsetBlend;

    const rightX = Math.cos(yaw);
    const rightZ = -Math.sin(yaw);

    // Adjust chase distance smoothly for large trucks vs sleek cars!
    const lenBonus = Math.max(0, (me.halfL || 2.4) - 2.4) * 1.45;
    me.mesh.chassis.visible = camMode !== 'COCKPIT';
    camera.up.set(0, 1, 0);

    if (camMode === 'CHASE') {
      const back = 8.4 + lenBonus + Math.min(2.2, (me.speedMs * 3.6) / 140) - (absDrift * 0.55);
      const tx = carX + Math.sin(yaw) * back + rightX * driftCamLatOffset;
      const tz = carZ + Math.cos(yaw) * back + rightZ * driftCamLatOffset;
      const ty = carY + 3.6 + lenBonus * 0.32 - (absDrift * 0.26);
      camTargetVec.set(tx, ty, tz);
      camera.position.lerp(camTargetVec, Math.min(1, 10 * dt));
      const lookAhead = 22;
      camera.lookAt(
        roadCenterX(me.dist + lookAhead) + driftCamYawLead,
        roadElevationY(me.dist + lookAhead) + 1.4,
        -(me.dist + lookAhead)
      );
    } else if (camMode === 'HOOD') {
      const tx = carX - Math.sin(yaw) * 0.9;
      const tz = carZ - Math.cos(yaw) * 0.9;
      camera.position.set(tx, carY + 1.65 + lenBonus * 0.25, tz);
      const lookAhead = 35;
      camera.lookAt(
        roadCenterX(me.dist + lookAhead) + driftCamYawLead,
        roadElevationY(me.dist + lookAhead) + 1.1,
        -(me.dist + lookAhead)
      );
    } else if (camMode === 'COCKPIT') {
      camera.position.set(carX, carY + 1.45 + lenBonus * 0.25, carZ + 0.15);
      const lookAhead = 32;
      camera.lookAt(
        roadCenterX(me.dist + lookAhead) + driftCamYawLead,
        roadElevationY(me.dist + lookAhead) + 1.25,
        -(me.dist + lookAhead)
      );
    } else {
      const tx = carX + Math.sin(yaw) * (14 + lenBonus) + rightX * driftCamLatOffset;
      const tz = carZ + Math.cos(yaw) * (14 + lenBonus) + rightZ * driftCamLatOffset;
      camTargetVec.set(tx, carY + 18.5, tz);
      camera.position.lerp(camTargetVec, Math.min(1, 8 * dt));
      const lookAhead = 26;
      camera.lookAt(
        roadCenterX(me.dist + lookAhead) + driftCamYawLead,
        roadElevationY(me.dist + lookAhead) + 0.5,
        -(me.dist + lookAhead)
      );
    }

    if (Math.abs(driftCamRoll) > 0.0004) {
      camera.rotateZ(driftCamRoll);
    }

    const driftFovBonus = isActivelyDrifting ? (absDrift * 4.8) : 0;
    const baseFov = me.isBoosting ? (me.nitroFlareTimer > 0 ? 85 : 80) : (input.brake ? 63 : 68);
    const targetFov = Math.min(88, baseFov + driftFovBonus);
    if (Math.abs(camera.fov - targetFov) > 0.05) {
      camera.fov += (targetFov - camera.fov) * Math.min(1, 8.5 * dt);
      camera.updateProjectionMatrix();
    }
    if (cameraShake > 0.005) {
      camera.position.x += (Math.random() - 0.5) * cameraShake;
      camera.position.y += (Math.random() - 0.5) * cameraShake * 0.7;
      cameraShake *= Math.pow(0.05, dt);
    } else {
      cameraShake = 0;
    }
  }

  function updateRaceHud(me) {
    const sorted = racers.slice().sort(function (a, b) { return b.dist - a.dist; });
    const rank = sorted.findIndex(function (r) { return r.isPlayer; }) + 1;
    setText('hud-rank', rank + '/6');
    const kmDone = (Math.min(trackDistanceMeters, me.dist) / 1000).toFixed(2);
    const kmTotal = (trackDistanceMeters / 1000).toFixed(0);
    setText('hud-dist', kmDone + '/' + kmTotal + ' KM');
    setText('hud-speed', Math.round(me.speedMs * 3.6) + ' KM/H');
    setText('hud-hp', Math.round(me.hp) + '%');
    setText('hud-nitro', Math.round(me.nitro) + '%');

    const hpEl = document.getElementById('hud-hp');
    if (hpEl) {
      hpEl.className = 'hud-stat-val ' + (me.hp > 60 ? 'green' : me.hp >= 30 ? 'gold' : 'red');
    }

    const isCritical = phase === 'RACING' && me.hp > 0 && me.hp < 30;
    setOverlayActive('critical-damage-overlay', isCritical);
    setOverlayActive('hud-hp-box', isCritical, 'crit-pulse');

    const isBoosting = phase === 'RACING' && !!me.isBoosting;
    setOverlayActive('nitro-speed-overlay', isBoosting);
    setOverlayActive('btn-nitro', isBoosting, 'boosting');
    setOverlayActive('btn-fire-gun', me.gunDeploy > 0.4, 'deployed');
    setOverlayActive('btn-fire-rocket', me.launcherDeploy > 0.4, 'deployed');

    const myPct = Math.max(0, Math.min(100, (me.dist / trackDistanceMeters) * 100));
    const fillEl = document.getElementById('track-fill');
    if (fillEl) fillEl.style.width = myPct.toFixed(1) + '%';
    const dotsEl = document.getElementById('track-dots');
    if (dotsEl) {
      if (dotsEl.children.length !== racers.length) {
        dotsEl.innerHTML = '';
        racers.forEach(function (r) {
          const dot = document.createElement('span');
          dot.className = 'track-dot' + (r.isPlayer ? ' me' : '');
          dotsEl.appendChild(dot);
        });
      }
      racers.forEach(function (r, idx) {
        const dot = dotsEl.children[idx];
        if (dot) {
          const pct = Math.max(0, Math.min(100, (r.dist / trackDistanceMeters) * 100));
          dot.style.left = pct.toFixed(1) + '%';
        }
      });
    }

    const driftEl = document.getElementById('hud-drift-pill');
    if (driftEl) {
      const isDrifting = phase === 'RACING' && me.driftTime > 0.14;
      driftEl.classList.toggle('active', isDrifting);
      if (isDrifting) {
        driftEl.textContent = me.driftTime >= 0.45
          ? '⚡ DRIFT ' + me.driftTime.toFixed(1) + 's • BOOST READY!'
          : '🔥 DRIFTING ' + me.driftTime.toFixed(1) + 's';
      }
    }

    updateWeaponCooldownRings(me);
    renderMinimap(me);
  }

  function updateSingleCooldownRing(btnId, ringId, textId, remaining, total, isLocked, stateKey, ringColor, ringGlow) {
    const btn = document.getElementById(btnId);
    const ring = document.getElementById(ringId);
    const badge = document.getElementById(textId);
    if (!btn || !ring) return;

    if (ringColor) btn.style.setProperty('--cd-ring-color', ringColor);
    if (ringGlow) btn.style.setProperty('--cd-ring-glow', ringGlow);

    const isCooling = !isLocked && phase === 'RACING' && remaining > 0.001 && total > 0;
    if (isCooling) {
      const ratio = Math.max(0, Math.min(1, remaining / total));
      const dashOffset = COOLDOWN_RING_CIRCUMFERENCE * (1 - ratio);
      ring.style.strokeDasharray = COOLDOWN_RING_CIRCUMFERENCE.toFixed(3);
      ring.style.strokeDashoffset = dashOffset.toFixed(2);
      btn.classList.add('cooling-down');
      btn.classList.remove('cooldown-ready-flash');
      if (badge) {
        const showTimeText = remaining >= 0.08;
        badge.classList.toggle('visible', showTimeText);
        if (showTimeText) {
          badge.textContent = remaining.toFixed(1) + 's';
        }
      }
      weaponCooldownUiState[stateKey] = true;
    } else {
      if (weaponCooldownUiState[stateKey]) {
        weaponCooldownUiState[stateKey] = false;
        btn.classList.remove('cooling-down');
        ring.style.strokeDashoffset = COOLDOWN_RING_CIRCUMFERENCE.toFixed(3);
        if (badge) {
          badge.classList.remove('visible');
          badge.textContent = '';
        }
        if (!isLocked && phase === 'RACING') {
          btn.classList.add('cooldown-ready-flash');
          setTimeout(function () {
            btn.classList.remove('cooldown-ready-flash');
          }, 290);
        }
      }
    }
  }

  function updateWeaponCooldownRings(me) {
    if (!me) return;
    const gunSpec = GUN_SPECS[me.gunId] || GUN_SPECS.NONE;
    const gunTotal = me.gunCooldownTotal || gunSpec.cooldown;
    const isPlasma = me.gunId === 'car_gun_plasma';
    updateSingleCooldownRing(
      'btn-fire-gun',
      'gun-cooldown-ring',
      'gun-cooldown-text',
      me.gunCooldown,
      gunTotal,
      false,
      'gunWasCooling',
      isPlasma ? '#38bdf8' : '#fbbf24',
      isPlasma ? 'rgba(56, 189, 248, 0.95)' : 'rgba(251, 191, 36, 0.95)'
    );

    const launcherSpec = LAUNCHER_SPECS[me.launcherId] || LAUNCHER_SPECS.NONE;
    const launcherTotal = me.rocketCooldownTotal || launcherSpec.cooldown;
    updateSingleCooldownRing(
      'btn-fire-rocket',
      'launcher-cooldown-ring',
      'launcher-cooldown-text',
      me.rocketCooldown,
      launcherTotal,
      false,
      'launcherWasCooling',
      '#fb7185',
      'rgba(248, 113, 113, 0.95)'
    );
  }

  function resetWeaponCooldownRings() {
    weaponCooldownUiState.gunWasCooling = false;
    weaponCooldownUiState.launcherWasCooling = false;
    [
      ['btn-fire-gun', 'gun-cooldown-ring', 'gun-cooldown-text'],
      ['btn-fire-rocket', 'launcher-cooldown-ring', 'launcher-cooldown-text']
    ].forEach(function (ids) {
      const btn = document.getElementById(ids[0]);
      const ring = document.getElementById(ids[1]);
      const badge = document.getElementById(ids[2]);
      if (btn) {
        btn.classList.remove('cooling-down');
        btn.classList.remove('cooldown-ready-flash');
        btn.classList.remove('deployed');
      }
      if (ring) ring.style.strokeDashoffset = COOLDOWN_RING_CIRCUMFERENCE.toFixed(3);
      if (badge) {
        badge.classList.remove('visible');
        badge.textContent = '';
      }
    });
  }

  function renderMinimap(me) {
    const now = performance.now();
    if (now - lastMinimapRenderTime < 40) return;
    lastMinimapRenderTime = now;
    if (!cachedMinimapCanvas) {
      cachedMinimapCanvas = document.getElementById('race-minimap-canvas');
      if (cachedMinimapCanvas) cachedMinimapCtx = cachedMinimapCanvas.getContext('2d');
    }
    if (!cachedMinimapCanvas || !cachedMinimapCtx) return;
    const canvas = cachedMinimapCanvas;
    const ctx2d = cachedMinimapCtx;

    const w = canvas.width;
    const h = canvas.height;
    ctx2d.clearRect(0, 0, w, h);

    const backRange = 65;
    const totalRange = 300;
    const minDist = me.dist - backRange;
    const meRoadX = roadCenterX(me.dist);
    const scaleX = 0.78;

    function toCanvasXY(distVal, worldXOffset) {
      const relDist = distVal - minDist;
      const py = h - (relDist / totalRange) * h;
      const px = (w * 0.5) + ((roadCenterX(distVal) - meRoadX + (worldXOffset || 0)) * scaleX);
      return [px, py];
    }

    ctx2d.lineCap = 'round';
    ctx2d.lineJoin = 'round';
    ctx2d.beginPath();
    for (let s = 0; s <= 24; s++) {
      const d = minDist + (s / 24) * totalRange;
      const pt = toCanvasXY(d, 0);
      if (s === 0) ctx2d.moveTo(pt[0], pt[1]);
      else ctx2d.lineTo(pt[0], pt[1]);
    }
    ctx2d.strokeStyle = 'rgba(51, 65, 85, 0.92)';
    ctx2d.lineWidth = 22;
    ctx2d.stroke();

    ctx2d.strokeStyle = 'rgba(56, 189, 248, 0.55)';
    ctx2d.lineWidth = 24;
    ctx2d.globalCompositeOperation = 'destination-over';
    ctx2d.stroke();
    ctx2d.globalCompositeOperation = 'source-over';

    ctx2d.save();
    ctx2d.setLineDash([4, 5]);
    ctx2d.strokeStyle = 'rgba(253, 224, 71, 0.55)';
    ctx2d.lineWidth = 1.3;
    ctx2d.stroke();
    ctx2d.restore();

    if (trackDistanceMeters >= minDist && trackDistanceMeters <= minDist + totalRange) {
      const fLeft = toCanvasXY(trackDistanceMeters, -ROAD_HALF_WIDTH);
      const fRight = toCanvasXY(trackDistanceMeters, ROAD_HALF_WIDTH);
      ctx2d.beginPath();
      ctx2d.moveTo(fLeft[0], fLeft[1]);
      ctx2d.lineTo(fRight[0], fRight[1]);
      ctx2d.strokeStyle = '#fbbf24';
      ctx2d.lineWidth = 3;
      ctx2d.stroke();
    }

    racers.forEach(function (r) {
      if (r.isPlayer) return;
      const clampedDist = Math.max(minDist + 8, Math.min(minDist + totalRange - 8, r.dist));
      const pt = toCanvasXY(clampedDist, r.laneOffset * 0.75);
      const rx = Math.max(8, Math.min(w - 8, pt[0]));
      const ry = Math.max(8, Math.min(h - 8, pt[1]));
      const hex = '#' + (r.colorHex || 0xa855f7).toString(16).padStart(6, '0');

      ctx2d.beginPath();
      ctx2d.arc(rx, ry, r.dist > minDist + totalRange || r.dist < minDist ? 3.4 : 4.6, 0, Math.PI * 2);
      ctx2d.fillStyle = hex;
      ctx2d.fill();
      ctx2d.lineWidth = 1.2;
      ctx2d.strokeStyle = '#ffffff';
      ctx2d.stroke();
    });

    const mePt = toCanvasXY(me.dist, me.laneOffset * 0.75);
    const mx = Math.max(10, Math.min(w - 10, mePt[0]));
    const my = mePt[1];
    ctx2d.save();
    ctx2d.translate(mx, my);
    ctx2d.beginPath();
    ctx2d.moveTo(0, -7);
    ctx2d.lineTo(5.5, 5);
    ctx2d.lineTo(0, 2.5);
    ctx2d.lineTo(-5.5, 5);
    ctx2d.closePath();
    ctx2d.fillStyle = '#fde68a';
    ctx2d.fill();
    ctx2d.lineWidth = 1.5;
    ctx2d.strokeStyle = '#f59e0b';
    ctx2d.stroke();
    ctx2d.restore();
  }

  function animate() {
    animationFrameId = requestAnimationFrame(animate);
    const dt = Math.min(0.05, clock ? clock.getDelta() : 0.016);
    if (document.hidden) return;
    stepSimulation(dt);
    if (renderer && scene && camera) {
      renderer.render(scene, camera);
    }
  }

  function onNitroButtonActivated() {
    if (phase !== 'RACING') return;
    const me = racers[0];
    if (!me || me.finished) return;
    if (me.nitro > 4) {
      me.wasNitroActive = true;
      triggerNitroIgnition(me);
    } else {
      showToast('⚡ Nitro Recharging!');
    }
  }

  function bindHoldButton(id, key, onPressCallback) {
    const el = document.getElementById(id);
    if (!el) return;
    const down = function (e) {
      e.preventDefault();
      try { if (e.pointerId !== undefined && el.setPointerCapture) el.setPointerCapture(e.pointerId); } catch (_) {}
      const wasDown = input[key];
      input[key] = true;
      el.classList.add('pressed');
      if (!wasDown && typeof onPressCallback === 'function') {
        onPressCallback();
      }
    };
    const up = function (e) {
      e.preventDefault();
      input[key] = false;
      el.classList.remove('pressed');
    };
    el.addEventListener('pointerdown', down);
    el.addEventListener('pointerup', up);
    el.addEventListener('pointercancel', up);
    el.addEventListener('lostpointercapture', up);
    el.addEventListener('contextmenu', function (e) { e.preventDefault(); });
    el.style.touchAction = 'none';
  }

  function bindControls() {
    bindHoldButton('btn-steer-left', 'left');
    bindHoldButton('btn-steer-right', 'right');
    bindHoldButton('btn-brake', 'brake');
    bindHoldButton('btn-nitro', 'nitro', onNitroButtonActivated);
    bindHoldButton('btn-fire-gun', 'fireGun');
    bindHoldButton('btn-fire-rocket', 'fireRocket');

    window.addEventListener('keydown', function (e) {
      if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') input.left = true;
      if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') input.right = true;
      if (e.key === 'ArrowDown' || e.key === 's' || e.key === 'S') input.brake = true;
      if (e.key === 'Shift' || e.key === 'n' || e.key === 'N') {
        if (!input.nitro) {
          input.nitro = true;
          onNitroButtonActivated();
        }
      }
      if (e.key === ' ' || e.key === 'f') input.fireGun = true;
      if (e.key === 'r' || e.key === 'R') input.fireRocket = true;
    });
    window.addEventListener('keyup', function (e) {
      if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') input.left = false;
      if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') input.right = false;
      if (e.key === 'ArrowDown' || e.key === 's' || e.key === 'S') input.brake = false;
      if (e.key === 'Shift' || e.key === 'n' || e.key === 'N') input.nitro = false;
      if (e.key === ' ' || e.key === 'f') input.fireGun = false;
      if (e.key === 'r' || e.key === 'R') input.fireRocket = false;
    });
  }

  function init(bootCfg) {
    window.__racingBooted = true;
    config = Object.assign({}, config, bootCfg || {});
    if (!renderer) {
      initThree();
      bindControls();
    } else {
      refreshGarageTurntable(config.carBodyId);
    }
    if (window.RacingBridge) {
      window.RacingBridge.init({
        roomCode: config.roomCode,
        onRemoteState: function (_source, pkt) {
          if (!pkt || !pkt.id || pkt.id === config.playerId) return;
          let target = racers.find(function (r) { return r.id === pkt.id; });
          if (!target && racers.length > 1) {
            target = racers.find(function (r) { return !r.isPlayer && !r.isRemoteHuman; });
            if (target) {
              target.id = pkt.id;
              target.name = pkt.name || target.name;
              target.isRemoteHuman = true;
            }
          }
          if (target) {
            target.dist = typeof pkt.dist === 'number' ? pkt.dist : target.dist;
            target.laneOffset = typeof pkt.lane === 'number' ? pkt.lane : target.laneOffset;
            target.hp = typeof pkt.hp === 'number' ? pkt.hp : target.hp;
          }
        },
        onVoiceChange: function (vs) {
          const btn = document.getElementById('hud-voice-btn');
          if (btn) {
            btn.classList.toggle('live', vs.joined && !vs.muted);
            btn.textContent = vs.joined ? (vs.muted ? '🔇 Muted' : '🎙️ Live (' + (vs.count + 1) + ')') : '🎙️ Voice';
          }
        }
      });
    }
    updateGarageUi();
    if (!animationFrameId) animate();

    if (config.mode === 'ONLINE' || config.mode === 'TOURNAMENT') {
      startRace(config.mode);
    }
  }

  function updateHostLoadout(nextCfg) {
    const prevBody = config.carBodyId;
    config = Object.assign({}, config, nextCfg || {});
    if (config.carBodyId !== prevBody) {
      refreshGarageTurntable(config.carBodyId);
    }
    updateGarageUi();
  }

  function selectDistance(km, btn) {
    trackDistanceMeters = km * 1000;
    document.querySelectorAll('.dist-chip').forEach(function (el) { el.classList.remove('active'); });
    if (btn) btn.classList.add('active');
  }

  function selectDifficulty(acc, btn) {
    config.botAccuracy = acc;
    document.querySelectorAll('.diff-chip').forEach(function (el) { el.classList.remove('active'); });
    if (btn) btn.classList.add('active');
  }

  function cycleCamera() {
    camIndex = (camIndex + 1) % CAM_MODES.length;
    const mode = CAM_MODES[camIndex];
    setText('hud-cam-btn', '📷 ' + mode);
    showToast('📷 Camera: ' + mode);
  }

  function returnToGarage() {
    phase = 'LOBBY';
    if (window.RacingAudio) window.RacingAudio.stopEngine();
    setOverlayActive('critical-damage-overlay', false);
    setOverlayActive('nitro-speed-overlay', false);
    setOverlayActive('hud-hp-box', false, 'crit-pulse');
    setOverlayActive('btn-nitro', false, 'boosting');
    setOverlayActive('btn-nitro', false, 'igniting');
    setOverlayActive('hud-drift-pill', false);
    resetWeaponCooldownRings();
    driftCamRoll = 0;
    driftCamLatOffset = 0;
    driftCamYawLead = 0;
    if (window.NitroParticleSystem) window.NitroParticleSystem.clear();
    document.getElementById('race-result-modal').style.display = 'none';
    document.getElementById('race-hud').style.display = 'none';
    document.getElementById('garage-lobby').style.display = 'flex';
    refreshGarageTurntable(config.carBodyId);
    updateGarageUi();
  }

  return {
    init,
    updateHostLoadout,
    startRace,
    selectDistance,
    selectDifficulty,
    cycleCamera,
    returnToGarage,
    setGarageTab,
    toggleGarageWeaponPreview,
    requestNameChange: function () {
      if (window.AndroidRacing && window.AndroidRacing.requestNameChange) {
        window.AndroidRacing.requestNameChange();
      }
    },
    requestRepair: function () {
      if (window.AndroidRacing && window.AndroidRacing.requestRepairCar) {
        window.AndroidRacing.requestRepairCar();
      }
    },
    openShop: function () {
      if (window.AndroidRacing && window.AndroidRacing.openArmoryShop) {
        window.AndroidRacing.openArmoryShop();
      }
    }
  };
})();
