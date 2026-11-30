/**
 * Apex Fury 3D — Professional WebGL Highway Combat Racing Engine (Three.js)
 * Features:
 * - Winding S-curve & rolling hills 3D neon highway (selectable 2 KM / 5 KM / 10 KM)
 * - 6 racers max per session (Player + 5 AI or synced Online/Bluetooth remote players)
 * - 4 Live mid-race Camera Angles: CHASE, HOOD, COCKPIT, DRONE
 * - Mid-road obstacles: Concrete Barriers, Traffic Cones, Oil Slicks, Explosive Barrels, Boost Pads, Traffic Vans
 * - Game Shop Armory loadouts: Car Bodies, Vulcan/Plasma Guns, Viper/Hellfire Rocket Launchers
 * - Real damage & durability persistence -> Wrecked cars require Game Coin repair before racing!
 */
window.CarRacingEngine = (function () {
  'use strict';

  const CAM_MODES = ['CHASE', 'HOOD', 'COCKPIT', 'DRONE'];

  const BODY_SPECS = {
    car_body_interceptor: { name: 'Interceptor V8', maxKmh: 286, accel: 42, armor: 1.05, handling: 1.1, color: 0x0ea5e9 },
    car_body_apex_gt: { name: 'Apex GT Carbon', maxKmh: 314, accel: 48, armor: 1.18, handling: 1.24, color: 0xf59e0b },
    car_body_titan_armor: { name: 'Titan Armored SUV', maxKmh: 296, accel: 44, armor: 1.55, handling: 1.04, color: 0xef4444 }
  };

  const GUN_SPECS = {
    NONE: { name: 'No Gun (Shop)', cooldown: 0.25, damage: 0, color: 0x94a3b8 },
    car_gun_none: { name: 'No Gun (Shop)', cooldown: 0.25, damage: 0, color: 0x94a3b8 },
    car_gun_vulcan: { name: 'Twin Vulcan', cooldown: 0.12, damage: 11, color: 0xfbbf24 },
    car_gun_plasma: { name: 'Plasma Rail', cooldown: 0.16, damage: 18, color: 0x38bdf8 }
  };

  const LAUNCHER_SPECS = {
    NONE: { name: 'No Launcher (Shop)', cooldown: 2.2, damage: 0, burst: 0 },
    car_launcher_none: { name: 'No Launcher (Shop)', cooldown: 2.2, damage: 0, burst: 0 },
    car_launcher_viper: { name: 'Viper Rocket', cooldown: 2.1, damage: 34, burst: 1 },
    car_launcher_hellfire: { name: 'Hellfire Quad', cooldown: 2.4, damage: 28, burst: 2 }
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
    carGunId: 'NONE',
    carLauncherId: 'NONE',
    carHpPercent: 100,
    gameCoins: 0
  };

  let trackDistanceMeters = 2000;
  let camIndex = 0;
  let phase = 'LOBBY'; // 'LOBBY' | 'COUNTDOWN' | 'RACING' | 'FINISHED'
  let countdownTimer = 0;
  let lastCountdownInt = 4;

  const ROAD_HALF_WIDTH = 13.5;
  const SEG_LEN = 12;
  const VISIBLE_SEGMENTS = 26;

  let roadSegments = [];
  let finishArchGroup = null;
  let horizonSunGroup = null;
  let racers = [];
  let obstacles = [];
  let projectiles = [];
  let explosions = [];
  let nitroParticles = [];
  let smokeParticles = [];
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
  // Note: world forward is -Z so zProg = distance in meters forward (z = -zProg)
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

  // --- Shared Geometries & Materials (60fps mobile optimization) ---
  let sharedMats = {};
  let sharedGeos = {};

  function createSunsetSkyTexture() {
    const c = document.createElement('canvas');
    c.width = 64;
    c.height = 256;
    const ctx = c.getContext('2d');
    const g = ctx.createLinearGradient(0, 0, 0, 256);
    g.addColorStop(0.0, '#090920');
    g.addColorStop(0.28, '#1e1b4b');
    g.addColorStop(0.55, '#6b21a8');
    g.addColorStop(0.76, '#ec4899');
    g.addColorStop(0.90, '#f97316');
    g.addColorStop(1.0, '#fde047');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, 64, 256);
    // Subtle horizon stars near top
    ctx.fillStyle = 'rgba(255,255,255,0.65)';
    for (let i = 0; i < 24; i++) {
      ctx.fillRect((i * 19) % 62, (i * 11) % 72, 1.4, 1.4);
    }
    const tex = new THREE.CanvasTexture(c);
    tex.minFilter = THREE.LinearFilter;
    return tex;
  }

  function createAsphaltTexture() {
    const c = document.createElement('canvas');
    c.width = 512;
    c.height = 256;
    const ctx = c.getContext('2d');

    // Rich dark asphalt base
    ctx.fillStyle = '#182032';
    ctx.fillRect(0, 0, 512, 256);

    // Fine highway grain & tire tracks
    ctx.fillStyle = 'rgba(255,255,255,0.035)';
    for (let i = 0; i < 650; i++) {
      ctx.fillRect((i * 73) % 512, (i * 41) % 256, 2, 4);
    }
    ctx.fillStyle = 'rgba(8,12,24,0.28)';
    ctx.fillRect(88, 0, 42, 256);
    ctx.fillRect(235, 0, 42, 256);
    ctx.fillRect(382, 0, 42, 256);

    // Colorful red/white racing curbs along outer shoulders
    for (let y = 0; y < 256; y += 32) {
      ctx.fillStyle = (y / 32) % 2 === 0 ? '#f43f5e' : '#f8fafc';
      ctx.fillRect(0, y, 16, 32);
      ctx.fillRect(496, y, 16, 32);
    }

    // Glowing neon cyan shoulder strips
    ctx.fillStyle = '#38bdf8';
    ctx.fillRect(18, 0, 7, 256);
    ctx.fillRect(487, 0, 7, 256);

    // Crisp gold dashed lane dividers (3 wide highway lanes)
    ctx.fillStyle = '#fde047';
    ctx.fillRect(171, 24, 9, 108);
    ctx.fillRect(332, 24, 9, 108);

    const tex = new THREE.CanvasTexture(c);
    tex.wrapS = THREE.ClampToEdgeWrapping;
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
    ctx.fillStyle = 'rgba(245, 158, 11, 0.85)';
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
    ctx.fillStyle = '#131630';
    ctx.fillRect(0, 0, 64, 128);
    for (let y = 8; y < 120; y += 12) {
      for (let x = 6; x < 58; x += 10) {
        if ((x * 7 + y * 13) % 5 !== 0) {
          ctx.fillStyle = (x + y) % 3 === 0 ? '#38bdf8' : ((x + y) % 2 === 0 ? '#f472b6' : '#fde047');
          ctx.fillRect(x, y, 6, 5);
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
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.35));
    renderer.setSize(window.innerWidth, window.innerHeight);

    scene = new THREE.Scene();
    scene.background = createSunsetSkyTexture();
    scene.fog = new THREE.FogExp2(0x1f1640, 0.0029);

    camera = new THREE.PerspectiveCamera(68, window.innerWidth / window.innerHeight, 0.4, 380);

    const hemi = new THREE.HemisphereLight(0xfda4af, 0x1e1b4b, 1.15);
    scene.add(hemi);

    const dir = new THREE.DirectionalLight(0xfff1d6, 1.45);
    dir.position.set(35, 75, 25);
    scene.add(dir);

    // Distant sunset cyber-sun + glowing magenta-gold corona
    horizonSunGroup = new THREE.Group();
    const sunOuter = new THREE.Mesh(
      new THREE.CircleGeometry(56, 20),
      new THREE.MeshBasicMaterial({ color: 0xec4899, transparent: true, opacity: 0.28, fog: false })
    );
    const sunCore = new THREE.Mesh(
      new THREE.CircleGeometry(36, 20),
      new THREE.MeshBasicMaterial({ color: 0xfde047, fog: false })
    );
    sunCore.position.z = 0.2;
    horizonSunGroup.add(sunOuter, sunCore);
    horizonSunGroup.name = 'horizon_sun';
    scene.add(horizonSunGroup);

    const asphaltTex = createAsphaltTexture();
    const skylineTex = createSkylineTexture();

    sharedMats = {
      asphalt: new THREE.MeshLambertMaterial({ map: asphaltTex }),
      shoulder: new THREE.MeshBasicMaterial({ color: 0x38bdf8 }),
      neonPink: new THREE.MeshBasicMaterial({ color: 0xf472b6 }),
      stripe: new THREE.MeshBasicMaterial({ color: 0xfef08a }),
      barrier: new THREE.MeshLambertMaterial({ color: 0x334155 }),
      pole: new THREE.MeshBasicMaterial({ color: 0x38bdf8 }),
      pillar: new THREE.MeshBasicMaterial({ map: skylineTex }),
      wheel: new THREE.MeshLambertMaterial({ color: 0x0b1120 }),
      rim: new THREE.MeshBasicMaterial({ color: 0xfbbf24 }),
      glass: new THREE.MeshLambertMaterial({ color: 0x0f172a }),
      tailLight: new THREE.MeshBasicMaterial({ color: 0xff2a55 }),
      headLight: new THREE.MeshBasicMaterial({ color: 0xfef9c3 }),
      nitroFlame: new THREE.MeshBasicMaterial({ color: 0x38bdf8 }),
      cone: new THREE.MeshLambertMaterial({ color: 0xf97316 }),
      oil: new THREE.MeshBasicMaterial({ color: 0x090d16 }),
      barrel: new THREE.MeshLambertMaterial({ color: 0xef4444 }),
      boost: new THREE.MeshBasicMaterial({ color: 0x10b981 }),
      boostChevron: new THREE.MeshBasicMaterial({ color: 0x6ee7b7 }),
      van: new THREE.MeshLambertMaterial({ color: 0x64748b }),
      gunMetal: new THREE.MeshLambertMaterial({ color: 0x475569 }),
      rocketPod: new THREE.MeshLambertMaterial({ color: 0xdc2626 }),
      bulletVulcan: new THREE.MeshBasicMaterial({ color: 0xfbbf24 }),
      bulletPlasma: new THREE.MeshBasicMaterial({ color: 0x38bdf8 }),
      nitroCore: new THREE.MeshBasicMaterial({ color: 0x38bdf8, transparent: true, opacity: 0.85, blending: THREE.AdditiveBlending, depthWrite: false }),
      nitroAccent: new THREE.MeshBasicMaterial({ color: 0xfde047, transparent: true, opacity: 0.85, blending: THREE.AdditiveBlending, depthWrite: false }),
      smokeLight: new THREE.MeshBasicMaterial({ color: 0xe2e8f0, transparent: true, opacity: 0.45, depthWrite: false }),
      smokeDark: new THREE.MeshBasicMaterial({ color: 0x64748b, transparent: true, opacity: 0.5, depthWrite: false }),
      sparkGold: new THREE.MeshBasicMaterial({ color: 0xfbbf24 }),
      sparkOrange: new THREE.MeshBasicMaterial({ color: 0xf97316 }),
      explosion: new THREE.MeshBasicMaterial({ color: 0xf97316, transparent: true, opacity: 0.88, depthWrite: false })
    };

    sharedGeos = {
      nitroStreak: new THREE.BoxGeometry(0.24, 0.2, 1.55),
      spark: new THREE.BoxGeometry(0.16, 0.16, 0.5),
      smoke: new THREE.SphereGeometry(0.42, 6, 5),
      bullet: new THREE.BoxGeometry(0.24, 0.24, 1.9),
      rocket: new THREE.CylinderGeometry(0.18, 0.24, 1.4, 7),
      explosion: new THREE.SphereGeometry(1.0, 8, 7),
      cone: new THREE.ConeGeometry(0.55, 1.35, 7),
      barrier: new THREE.BoxGeometry(3.2, 1.25, 0.9),
      barrel: new THREE.CylinderGeometry(0.65, 0.65, 1.5, 8),
      oil: new THREE.CylinderGeometry(2.0, 2.0, 0.08, 10),
      boost: new THREE.BoxGeometry(3.0, 0.12, 4.8),
      van: new THREE.BoxGeometry(2.3, 1.8, 5.0),
      wheel: new THREE.CylinderGeometry(0.44, 0.44, 0.36, 10),
      rimHub: new THREE.CylinderGeometry(0.24, 0.24, 0.39, 8)
    };
    sharedGeos.wheel.rotateZ(Math.PI / 2);
    sharedGeos.rimHub.rotateZ(Math.PI / 2);
    sharedGeos.rocket.rotateX(Math.PI / 2);

    buildRoadPool();
    initEffectPools();
    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.init(scene, 'nitro-hud-particles');
    }
    window.addEventListener('resize', onResize);
    camTargetVec = new THREE.Vector3();
    clock = new THREE.Clock();
  }

  function initEffectPools() {
    effectPools = {
      nitro: [],
      smoke: [],
      spark: [],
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
    for (let i = 0; i < 46; i++) {
      const m = new THREE.Mesh(sharedGeos.smoke, sharedMats.smokeLight);
      m.visible = false;
      scene.add(m);
      effectPools.smoke.push({ mesh: m, inUse: false, isSpark: false, vx: 0, vy: 0, vz: 0, age: 0, maxAge: 0.5 });
    }
    for (let i = 0; i < 32; i++) {
      const m = new THREE.Mesh(sharedGeos.spark, i % 2 === 0 ? sharedMats.sparkGold : sharedMats.sparkOrange);
      m.visible = false;
      scene.add(m);
      effectPools.spark.push({ mesh: m, inUse: false, isSpark: true, vx: 0, vy: 0, vz: 0, age: 0, maxAge: 0.32 });
    }
    for (let i = 0; i < 36; i++) {
      const m = new THREE.Mesh(sharedGeos.bullet, sharedMats.bulletVulcan);
      m.visible = false;
      scene.add(m);
      effectPools.bullet.push({ mesh: m, inUse: false });
    }
    for (let i = 0; i < 12; i++) {
      const m = new THREE.Mesh(sharedGeos.rocket, sharedMats.rim);
      m.visible = false;
      scene.add(m);
      effectPools.rocket.push({ mesh: m, inUse: false });
    }
    for (let i = 0; i < 8; i++) {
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
    const railGeo = new THREE.BoxGeometry(0.65, 1.15, SEG_LEN + 0.45);
    const gantryPostGeo = new THREE.BoxGeometry(0.55, 8.6, 0.55);
    const gantryBarGeo = new THREE.BoxGeometry(ROAD_HALF_WIDTH * 2 + 2.2, 0.5, 0.55);
    const pillarGeo = new THREE.BoxGeometry(7.2, 34, 7.2);

    for (let i = 0; i < VISIBLE_SEGMENTS; i++) {
      const grp = new THREE.Group();

      // Single textured asphalt + curbs + neon lines + gold dashes slab
      const roadMesh = new THREE.Mesh(roadGeo, sharedMats.asphalt);
      roadMesh.position.y = -0.25;
      grp.add(roadMesh);

      // Guardrails
      const lRail = new THREE.Mesh(railGeo, sharedMats.barrier);
      lRail.position.set(-ROAD_HALF_WIDTH - 0.4, 0.55, 0);
      grp.add(lRail);

      const rRail = new THREE.Mesh(railGeo, sharedMats.barrier);
      rRail.position.set(ROAD_HALF_WIDTH + 0.4, 0.55, 0);
      grp.add(rRail);

      // Sleek Neon Highway Gantry Arches (every 5th segment -> dramatic speed sense, low draw calls)
      if (i % 5 === 0) {
        const neonMat = i % 10 === 0 ? sharedMats.shoulder : sharedMats.neonPink;
        const lPost = new THREE.Mesh(gantryPostGeo, sharedMats.barrier);
        lPost.position.set(-ROAD_HALF_WIDTH - 1.0, 4.3, 0);
        const rPost = new THREE.Mesh(gantryPostGeo, sharedMats.barrier);
        rPost.position.set(ROAD_HALF_WIDTH + 1.0, 4.3, 0);
        const topBar = new THREE.Mesh(gantryBarGeo, neonMat);
        topBar.position.set(0, 8.6, 0);
        grp.add(lPost, rPost, topBar);
      }

      // Lit cyber-sunset skyline towers along flanks
      if (i % 4 === 0) {
        const side = i % 8 === 0 ? -1 : 1;
        const pillar = new THREE.Mesh(pillarGeo, sharedMats.pillar);
        pillar.position.set(side * (ROAD_HALF_WIDTH + 20 + (i % 3) * 6), 13, 0);
        grp.add(pillar);
      }

      scene.add(grp);
      roadSegments.push(grp);
    }

    // Checkered Finish Arch
    finishArchGroup = new THREE.Group();
    const archLeft = new THREE.Mesh(new THREE.BoxGeometry(1.4, 11.5, 1.4), sharedMats.rim);
    archLeft.position.set(-ROAD_HALF_WIDTH - 0.3, 5.75, 0);
    const archRight = new THREE.Mesh(new THREE.BoxGeometry(1.4, 11.5, 1.4), sharedMats.rim);
    archRight.position.set(ROAD_HALF_WIDTH + 0.3, 5.75, 0);
    const archTop = new THREE.Mesh(
      new THREE.BoxGeometry(ROAD_HALF_WIDTH * 2 + 2.4, 2.5, 1.6),
      new THREE.MeshBasicMaterial({ map: createCheckeredBannerTexture() })
    );
    archTop.position.set(0, 10.8, 0);
    finishArchGroup.add(archLeft, archRight, archTop);
    scene.add(finishArchGroup);
  }

  function createCarMesh(bodyColorHex, gunId, launcherId) {
    const carGroup = new THREE.Group();
    const chassisGroup = new THREE.Group();
    carGroup.add(chassisGroup);

    const paintMat = new THREE.MeshLambertMaterial({ color: bodyColorHex });
    const glowMat = new THREE.MeshBasicMaterial({ color: bodyColorHex, transparent: true, opacity: 0.42, depthWrite: false });

    // Neon underglow strip beneath supercar
    const underglow = new THREE.Mesh(new THREE.PlaneGeometry(2.55, 4.9), glowMat);
    underglow.rotation.x = -Math.PI / 2;
    underglow.position.y = 0.06;
    carGroup.add(underglow);

    // Sculpted lower body
    const lower = new THREE.Mesh(new THREE.BoxGeometry(2.28, 0.66, 4.75), paintMat);
    lower.position.y = 0.58;
    chassisGroup.add(lower);

    // Aero wedge hood + center racing stripe
    const hood = new THREE.Mesh(new THREE.BoxGeometry(2.06, 0.38, 1.75), paintMat);
    hood.position.set(0, 0.84, -1.35);
    hood.rotation.x = 0.1;
    chassisGroup.add(hood);

    const stripe = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.06, 4.55), sharedMats.headLight);
    stripe.position.set(0, 0.94, 0.0);
    chassisGroup.add(stripe);

    // Sleek tinted glass cockpit
    const cabin = new THREE.Mesh(new THREE.BoxGeometry(1.72, 0.52, 2.0), sharedMats.glass);
    cabin.position.set(0, 1.18, 0.15);
    chassisGroup.add(cabin);

    // Rear GT spoiler wing + twin struts
    const wing = new THREE.Mesh(new THREE.BoxGeometry(2.3, 0.12, 0.56), paintMat);
    wing.position.set(0, 1.38, 2.12);
    chassisGroup.add(wing);

    // Full-width LED tail light bar + twin headlights
    const tailBar = new THREE.Mesh(new THREE.BoxGeometry(1.92, 0.18, 0.1), sharedMats.tailLight);
    tailBar.position.set(0, 0.72, 2.38);
    const headL = new THREE.Mesh(new THREE.BoxGeometry(0.5, 0.18, 0.1), sharedMats.headLight);
    headL.position.set(-0.72, 0.64, -2.38);
    const headR = new THREE.Mesh(new THREE.BoxGeometry(0.5, 0.18, 0.1), sharedMats.headLight);
    headR.position.set(0.72, 0.64, -2.38);
    chassisGroup.add(tailBar, headL, headR);

    // Nitro exhaust flames
    const flameGeo = new THREE.ConeGeometry(0.24, 1.3, 7);
    flameGeo.rotateX(Math.PI / 2);
    const flameL = new THREE.Mesh(flameGeo, sharedMats.nitroFlame);
    flameL.position.set(-0.46, 0.44, 2.88);
    flameL.visible = false;
    const flameR = new THREE.Mesh(flameGeo, sharedMats.nitroFlame);
    flameR.position.set(0.46, 0.44, 2.88);
    flameR.visible = false;
    chassisGroup.add(flameL, flameR);

    // Roof Gun Turret (if owned & equipped)
    if (!isNoGun(gunId)) {
      const gunBase = new THREE.Mesh(new THREE.BoxGeometry(0.68, 0.22, 0.68), sharedMats.gunMetal);
      gunBase.position.set(0, 1.52, -0.05);
      const barrelMat = gunId === 'car_gun_plasma' ? sharedMats.bulletPlasma : sharedMats.gunMetal;
      const b1 = new THREE.Mesh(new THREE.BoxGeometry(0.14, 0.14, 1.35), barrelMat);
      b1.position.set(-0.18, 1.62, -0.6);
      const b2 = new THREE.Mesh(new THREE.BoxGeometry(0.14, 0.14, 1.35), barrelMat);
      b2.position.set(0.18, 1.62, -0.6);
      chassisGroup.add(gunBase, b1, b2);
    }

    // Side Rocket Launcher Pod (if owned & equipped)
    if (!isNoLauncher(launcherId)) {
      const pod = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.4, 1.12), sharedMats.rocketPod);
      pod.position.set(1.18, 1.22, 0.2);
      chassisGroup.add(pod);
      if (launcherId === 'car_launcher_hellfire') {
        const pod2 = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.4, 1.12), sharedMats.rocketPod);
        pod2.position.set(-1.18, 1.22, 0.2);
        chassisGroup.add(pod2);
      }
    }

    // 4 Spinning Wheels with gold alloy rims
    const wheels = [];
    const wheelOffsets = [
      [-1.14, 0.44, -1.45],
      [1.14, 0.44, -1.45],
      [-1.14, 0.44, 1.45],
      [1.14, 0.44, 1.45]
    ];
    wheelOffsets.forEach(function (off) {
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
      flameL: flameL,
      flameR: flameR
    };
  }

  function releasePoolArray(pool) {
    if (!pool) return;
    for (let i = 0; i < pool.length; i++) {
      pool[i].inUse = false;
      pool[i].mesh.visible = false;
    }
  }

  function clearSceneEntities() {
    racers.forEach(function (r) { if (r.mesh) scene.remove(r.mesh.group); });
    obstacles.forEach(function (o) { if (o.mesh) scene.remove(o.mesh); });
    if (effectPools) {
      releasePoolArray(effectPools.nitro);
      releasePoolArray(effectPools.smoke);
      releasePoolArray(effectPools.spark);
      releasePoolArray(effectPools.bullet);
      releasePoolArray(effectPools.rocket);
      releasePoolArray(effectPools.explosion);
    }
    if (window.NitroParticleSystem) window.NitroParticleSystem.clear();
    racers = [];
    obstacles = [];
    projectiles = [];
    explosions = [];
    nitroParticles = [];
    smokeParticles = [];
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

    // 1. Emit pooled GPU additive plasma cloud + rear asphalt light + HUD warp streaks
    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.emitExhaustStream(
        racer.mesh.group.position,
        yaw,
        pitch,
        racer.speedMs,
        racer.isPlayer
      );
    }

    // 2. Emit pooled additive exhaust plasma ribbons behind tailpipes (zero per-frame allocations)
    if (nitroParticles.length >= 36) return;
    const sinY = Math.sin(yaw);
    const cosY = Math.cos(yaw);
    for (let s = 0; s < 2; s++) {
      const slot = acquireFromPool(effectPools.nitro);
      if (!slot) break;
      const latOff = s === 0 ? -0.46 : 0.46;
      const backDist = 2.65 + Math.random() * 0.35;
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
      const s = 0.52 + Math.random() * 0.35;
      slot.mesh.scale.set(s, s, s);
    } else {
      slot.mesh.material = colorHex === 0xf97316 ? sharedMats.sparkOrange : sharedMats.sparkGold;
      slot.mesh.scale.set(1, 1, 1);
    }
    slot.mesh.position.set(x, y, z);
    slot.vx = (Math.random() - 0.5) * (isSpark ? 14 : 2.4);
    slot.vy = isSpark ? (3 + Math.random() * 5.5) : (2.0 + Math.random() * 2.2);
    slot.vz = (Math.random() - 0.5) * (isSpark ? 14 : 2.4);
    slot.age = 0;
    slot.maxAge = isSpark ? 0.3 : 0.6;
    smokeParticles.push(slot);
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
      const latOff = s === 0 ? -1.08 : 1.08;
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

    if (racer.driftTime > 0.45 && Math.random() < 0.25) {
      spawnSmokeOrSpark(cx + (racer.driftDir * -0.9), cy + 0.3, cz + 1.4, true, 0xfbbf24);
    }
  }

  function spawnObstacles(distTotal) {
    const count = Math.floor(distTotal / 74);
    // Weighted with extra BOOST pads so racing feels fast, rewarding, and tactical
    const types = ['BOOST', 'CONE', 'BARRIER', 'BOOST', 'BARREL', 'OIL', 'VAN'];
    for (let i = 1; i <= count; i++) {
      const d = 120 + i * 70 + (Math.sin(i * 7.3) * 14);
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
        mesh = new THREE.Mesh(sharedGeos.barrier, sharedMats.barrier);
        hp = 40;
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
        mesh = new THREE.Mesh(sharedGeos.boost, sharedMats.boost);
        hp = 999;
        radius = 2.35;
      } else { // VAN traffic blocker
        const vanGrp = new THREE.Group();
        const vanBody = new THREE.Mesh(sharedGeos.van, sharedMats.van);
        vanBody.position.y = 1.0;
        vanGrp.add(vanBody);
        mesh = vanGrp;
        hp = 50;
        radius = 2.05;
      }

      const cx = roadCenterX(d) + lane;
      const cy = roadElevationY(d) + (t === 'OIL' || t === 'BOOST' ? 0.08 : (t === 'VAN' ? 0.0 : 0.7));
      mesh.position.set(cx, cy, -d);
      mesh.rotation.y = -Math.atan(roadSlopeDerivX(d));
      mesh.visible = d < 310; // Distance-culled in stepSimulation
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
    const aiNames = ['NitroKiran', 'ViperZayn', 'ApexRafi', 'DriftNadia', 'TurboSiam'];
    const aiColors = [0xa855f7, 0x10b981, 0xec4899, 0x6366f1, 0xf97316];

    // Fair 2x3 motorsport starting grid (player starts P3/center row, right in the pack!)
    const gridDists = [14, 19, 19, 14, 10, 10];
    const gridLanes = [0, -5.0, 5.0, -5.0, 5.0, 0];

    // Fair AI top speed scaled directly against the player's equipped car
    // Casual (<=40): 85-90% | Pro (41-75): 92-97% | Apex Legend (>75): 96-101%
    const accNorm = Math.max(0, Math.min(1, (config.botAccuracy - 25) / 65));
    const baseAiRatio = 0.855 + accNorm * 0.115;

    for (let i = 0; i < 6; i++) {
      const isMe = i === 0;
      const startDist = gridDists[i];
      const startLane = gridLanes[i];
      const tierSpread = (i - 3) * 0.014; // Tight competitive pack spread
      const aiMaxKmh = playerBody.maxKmh * (baseAiRatio + tierSpread);
      const bSpec = isMe ? playerBody : {
        maxKmh: aiMaxKmh,
        accel: playerBody.accel * (0.86 + accNorm * 0.11),
        armor: 1.0,
        handling: 1.02,
        color: aiColors[(i - 1) % aiColors.length]
      };
      const gId = isMe ? config.carGunId : (i % 2 === 0 ? 'car_gun_vulcan' : 'NONE');
      const lId = isMe ? config.carLauncherId : (i === 5 && config.botAccuracy >= 70 ? 'car_launcher_viper' : 'NONE');

      const mesh = createCarMesh(bSpec.color, gId, lId);
      scene.add(mesh.group);

      racers.push({
        id: isMe ? config.playerId : 'bot_' + i,
        name: isMe ? config.playerName : aiNames[i - 1],
        colorHex: bSpec.color,
        isPlayer: isMe,
        isRemoteHuman: false,
        dist: startDist,
        laneOffset: startLane,
        latVel: 0,
        speedMs: 0,
        maxSpeedMs: bSpec.maxKmh / 3.6,
        accel: bSpec.accel,
        armor: bSpec.armor,
        handling: bSpec.handling,
        hp: isMe ? config.carHpPercent : 100,
        nitro: 100,
        gunCooldown: 0,
        gunCooldownTotal: 0,
        rocketCooldown: 0,
        rocketCooldownTotal: 0,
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

    // Update Gun/Launcher HUD locks
    const gunBtn = document.getElementById('btn-fire-gun');
    if (gunBtn) gunBtn.classList.toggle('locked', isNoGun(config.carGunId));
    const rocketBtn = document.getElementById('btn-fire-rocket');
    if (rocketBtn) rocketBtn.classList.toggle('locked', isNoLauncher(config.carLauncherId));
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
    if (isNoGun(racer.gunId)) {
      if (racer.isPlayer) {
        showToast('🛒 Buy & Equip a Car Gun in Game Shop!');
      }
      return;
    }
    const spec = GUN_SPECS[racer.gunId];
    if (!spec || racer.gunCooldown > 0) return;
    racer.gunCooldown = spec.cooldown;
    racer.gunCooldownTotal = spec.cooldown;

    if (racer.isPlayer && window.RacingAudio) {
      window.RacingAudio.playGunShot(racer.gunId === 'car_gun_plasma');
    }

    const slot = acquireFromPool(effectPools && effectPools.bullet);
    if (!slot) return;
    slot.mesh.material = racer.gunId === 'car_gun_plasma' ? sharedMats.bulletPlasma : sharedMats.bulletVulcan;
    const d = racer.dist + 3.2;
    const x = roadCenterX(d) + racer.laneOffset;
    const y = roadElevationY(d) + 1.3;
    slot.mesh.position.set(x, y, -d);

    projectiles.push({
      kind: 'BULLET',
      ownerId: racer.id,
      dist: d,
      laneOffset: racer.laneOffset,
      speedMs: racer.speedMs + 98,
      damage: spec.damage,
      ttl: 1.3,
      poolSlot: slot,
      mesh: slot.mesh
    });
  }

  function fireRocketFromRacer(racer) {
    if (isNoLauncher(racer.launcherId)) {
      if (racer.isPlayer) {
        showToast('🚀 Buy & Equip a Rocket Launcher in Game Shop!');
      }
      return;
    }
    const spec = LAUNCHER_SPECS[racer.launcherId];
    if (!spec || racer.rocketCooldown > 0) return;
    racer.rocketCooldown = spec.cooldown;
    racer.rocketCooldownTotal = spec.cooldown;

    if (racer.isPlayer && window.RacingAudio) {
      window.RacingAudio.playRocketLaunch();
    }
    if (racer.isPlayer) cameraShake = Math.max(cameraShake, 0.28);

    for (let b = 0; b < spec.burst; b++) {
      const slot = acquireFromPool(effectPools && effectPools.rocket);
      if (!slot) break;
      const d = racer.dist + 3.0 + b * 1.5;
      const lane = racer.laneOffset + (b === 1 ? -0.9 : 0.0);
      slot.mesh.position.set(roadCenterX(d) + lane, roadElevationY(d) + 1.4, -d);

      projectiles.push({
        kind: 'ROCKET',
        ownerId: racer.id,
        dist: d,
        laneOffset: lane,
        speedMs: racer.speedMs + 75,
        damage: spec.damage,
        ttl: 2.2,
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
      slot.maxAge = 0.5;
      slot.maxScale = scale || 5.5;
      explosions.push(slot);
    }
    for (let sp = 0; sp < 5; sp++) {
      spawnSmokeOrSpark(x, y + 0.5, z, true, sp % 2 === 0 ? 0xfef08a : 0xf97316);
    }
    cameraShake = Math.max(cameraShake, 0.55);
    if (window.RacingAudio) window.RacingAudio.playExplosion();
  }

  function applyDamageToRacer(racer, dmg, attackerId) {
    if (racer.finished || racer.hp <= 0) return;
    const mitigated = dmg / (racer.armor || 1.0);
    racer.hp = Math.max(0, racer.hp - mitigated);
    if (racer.isPlayer) {
      if (dmg >= 4) cameraShake = Math.max(cameraShake, 0.42);
      if (window.RacingAudio) window.RacingAudio.playImpact();
      reportPlayerHp(false);
      if (racer.hp <= 0) {
        racer.speedMs = 0;
        spawnExplosion(racer.mesh.group.position.x, racer.mesh.group.position.y + 1, racer.mesh.group.position.z, 6.5);
        finishRace(true);
      }
    } else if (racer.hp <= 0) {
      // Rival disabled -> spins out and reboots at 55 HP after slowdown
      racer.spinTimer = 1.8;
      racer.speedMs *= 0.25;
      racer.hp = 55;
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
        ? 'Your car hit 0% HP! Repair it with Game Coins to get back on the highway.'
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

  function stepSimulation(dt) {
    if (phase === 'LOBBY') {
      // Gentle cinematic preview orbit over starting grid
      const t = performance.now() * 0.0005;
      const d = 12;
      driftCamRoll = 0;
      driftCamLatOffset = 0;
      driftCamYawLead = 0;
      camera.up.set(0, 1, 0);
      camera.position.set(roadCenterX(d) + Math.sin(t) * 18, roadElevationY(d) + 8.5, -d + 16);
      camera.lookAt(roadCenterX(d + 25), roadElevationY(d + 25) + 1.5, -(d + 25));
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
      return;
    }

    if (phase !== 'RACING') return;

    const raceElapsed = performance.now() * 0.001;
    // Update racers physics & AI
    racers.forEach(function (r, idx) {
      if (r.gunCooldown > 0) r.gunCooldown = Math.max(0, r.gunCooldown - dt);
      if (r.rocketCooldown > 0) r.rocketCooldown = Math.max(0, r.rocketCooldown - dt);
      if (r.spinTimer > 0) r.spinTimer -= dt;
      if (r.boostTimer > 0) r.boostTimer -= dt;
      if (r.nitroFlareTimer > 0) r.nitroFlareTimer = Math.max(0, r.nitroFlareTimer - dt);
      if (r.driftBoostTimer > 0) r.driftBoostTimer -= dt;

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
        // AI avoids nearby obstacles & weaves along lanes + shoots ahead
        const aiFactor = Math.max(0.4, Math.min(1.05, config.botAccuracy / 90));
        let desiredLane = ((idx % 5) - 2) * 4.2 + Math.sin(raceElapsed * 0.7 + idx) * 2.2;
        for (let k = 0; k < obstacles.length; k++) {
          const ob = obstacles[k];
          if (!ob.destroyed && ob.type !== 'BOOST' && ob.dist > r.dist && ob.dist - r.dist < 38) {
            if (Math.abs(ob.laneOffset - r.laneOffset) < 3.0) {
              desiredLane = ob.laneOffset > 0 ? -6.5 : 6.5;
              break;
            }
          }
        }
        const diff = desiredLane - r.laneOffset;
        steerDir = Math.max(-1, Math.min(1, diff * 0.45));
        usingNitro = aiFactor > 0.75 && r.nitro > 35 && Math.sin(raceElapsed + idx) > 0.85;
        // AI combat fire occasionally at high accuracy
        if (racers[0] && Math.abs(racers[0].dist - r.dist) < 42 && Math.random() < 0.015 * aiFactor) {
          fireGunFromRacer(r);
        }
      }

      if (r.spinTimer > 0) {
        steerDir = Math.sin(r.spinTimer * 18);
      }

      // High-speed Drift Mechanic: steering while fast (>= 145 km/h) slides rear + emits tire smoke,
      // releasing cleanly after >= 0.45s grants a Drift Exit Speed Boost + bonus Nitro!
      const speedKmhNow = r.speedMs * 3.6;
      const isSteeringHard = Math.abs(steerDir) > 0.55 && !braking && r.spinTimer <= 0;
      if (isSteeringHard && speedKmhNow >= 145) {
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

      // Slipstream Drafting: trailing closely behind a rival boosts player speed & Nitro!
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

      // Forward physics (Auto-gas + Nitro + Drift Boost + Slipstream + Fair AI rubber-banding)
      const curveDrag = Math.abs(roadSlopeDerivX(r.dist)) * 6.5;
      const hasNitroBoost = usingNitro || r.boostTimer > 0;
      const hasDriftBoost = r.driftBoostTimer > 0;
      const hasSlipstream = r.isPlayer && (r.slipstreamTimer || 0) > 0.25;
      let speedMult = hasNitroBoost ? 1.30 : (hasDriftBoost ? 1.18 : 1.0);
      if (hasSlipstream) speedMult += 0.11;

      // Gentle AI pack balancing so leaders never become mathematically unbeatable
      if (!r.isPlayer && !r.isRemoteHuman && racers[0]) {
        const leadGap = r.dist - racers[0].dist;
        if (leadGap > 42) {
          speedMult *= 0.86;
        } else if (leadGap < -85) {
          speedMult *= 1.05;
        }
      }

      const topSpeed = (r.maxSpeedMs * speedMult) - curveDrag;
      if (braking) {
        r.speedMs = Math.max(12, r.speedMs - 55 * dt);
      } else if (r.spinTimer > 0) {
        r.speedMs = Math.max(16, r.speedMs - 22 * dt);
      } else {
        const accelFactor = hasNitroBoost ? 1.65 : (hasDriftBoost ? 1.38 : (hasSlipstream ? 1.22 : 1.0));
        if (r.speedMs < topSpeed) {
          r.speedMs = Math.min(topSpeed, r.speedMs + r.accel * accelFactor * dt);
        } else {
          r.speedMs = Math.max(topSpeed, r.speedMs - 12 * dt);
        }
      }

      if (usingNitro) {
        r.nitro = Math.max(0, r.nitro - 21 * dt);
      } else {
        r.nitro = Math.min(100, r.nitro + (hasSlipstream ? 18 : 11.5) * dt);
      }

      // Lateral steering physics (crisp responsive supercar handling)
      const driftCornerMult = r.driftTime > 0.12 ? 1.2 : 1.0;
      const targetLatVel = steerDir * 15.8 * r.handling * driftCornerMult;
      r.latVel += (targetLatVel - r.latVel) * Math.min(1, 10.5 * dt);
      r.laneOffset += r.latVel * dt;

      // Forgiving guardrail deflection (gentle speed scrub + minimal scrape damage)
      if (Math.abs(r.laneOffset) > ROAD_HALF_WIDTH - 1.5) {
        r.laneOffset = Math.sign(r.laneOffset) * (ROAD_HALF_WIDTH - 1.5);
        r.latVel *= -0.22;
        r.speedMs *= 0.975;
        if (r.mesh && Math.random() < 0.45) {
          spawnSmokeOrSpark(r.mesh.group.position.x + Math.sign(r.laneOffset) * 1.1, r.mesh.group.position.y + 0.5, r.mesh.group.position.z, true, 0xfbbf24);
        }
        if (r.isPlayer) applyDamageToRacer(r, 1.8 * dt * 10, null);
      }

      r.dist += r.speedMs * dt;
      const isNitroActive = hasNitroBoost || hasDriftBoost;
      r.isBoosting = isNitroActive;
      if (isNitroActive && !r.wasNitroActive) {
        triggerNitroIgnition(r);
      }
      r.wasNitroActive = isNitroActive;

      if (r.mesh) {
        r.mesh.flameL.visible = isNitroActive;
        r.mesh.flameR.visible = isNitroActive;
        if (isNitroActive) {
          const flareBoost = r.nitroFlareTimer > 0 ? 1.75 : 1.0;
          const flickerLen = (0.9 + Math.random() * 0.65) * flareBoost;
          const flickerRad = (0.85 + Math.random() * 0.35) * (r.nitroFlareTimer > 0 ? 1.3 : 1.0);
          r.mesh.flameL.scale.set(flickerRad, flickerRad, flickerLen);
          r.mesh.flameR.scale.set(flickerRad, flickerRad, flickerLen);
          spawnNitroTrail(r);
        }
        // Damaged engine smoke & warning sparks when car HP < 45% (heavier below 30%)
        if (r.hp < 45 && Math.random() < (r.hp < 30 ? 0.42 : 0.18)) {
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

    // Moving traffic vans + distance culling + obstacle collisions
    const pDistNow = racers[0] ? racers[0].dist : 0;
    for (let i = 0; i < obstacles.length; i++) {
      const ob = obstacles[i];
      if (ob.destroyed) continue;
      const inView = ob.dist >= pDistNow - 24 && ob.dist <= pDistNow + 295;
      if (ob.mesh.visible !== inView) ob.mesh.visible = inView;
      if (ob.vanSpeed > 0 && ob.dist >= pDistNow - 60 && ob.dist <= pDistNow + 320) {
        ob.dist += ob.vanSpeed * dt;
        const vy = roadElevationY(ob.dist);
        const vx = roadCenterX(ob.dist) + ob.laneOffset;
        ob.mesh.position.set(vx, vy, -ob.dist);
        ob.mesh.rotation.y = -Math.atan(roadSlopeDerivX(ob.dist));
      }

      if (!inView) continue;
      for (let rIdx = 0; rIdx < racers.length; rIdx++) {
        const r = racers[rIdx];
        if (Math.abs(r.dist - ob.dist) < 2.6 && Math.abs(r.laneOffset - ob.laneOffset) < ob.radius + 0.9) {
          if (ob.type === 'BOOST') {
            r.boostTimer = 1.6;
            r.nitro = Math.min(100, r.nitro + 30);
            if (r.isPlayer) showToast('⚡ NITRO PAD!');
          } else if (ob.type === 'OIL') {
            if (r.spinTimer <= 0) {
              r.spinTimer = 1.1;
              r.speedMs *= 0.72;
              if (r.isPlayer) showToast('🛢️ OIL SLICK! Watch traction!');
            }
          } else {
            ob.destroyed = true;
            ob.mesh.visible = false;
            r.speedMs *= (ob.type === 'CONE' ? 0.88 : 0.56);
            const hitDmg = ob.type === 'CONE' ? 4 : ob.type === 'BARREL' ? 24 : 18;
            if (ob.type === 'BARREL') {
              spawnExplosion(ob.mesh.position.x, ob.mesh.position.y + 1, ob.mesh.position.z, 5.2);
            }
            applyDamageToRacer(r, hitDmg, null);
          }
        }
      }
    }

    // Car-to-Car bumping
    for (let i = 0; i < racers.length; i++) {
      for (let j = i + 1; j < racers.length; j++) {
        const a = racers[i];
        const b = racers[j];
        if (Math.abs(a.dist - b.dist) < 4.2 && Math.abs(a.laneOffset - b.laneOffset) < 2.2) {
          const push = a.laneOffset <= b.laneOffset ? -1.4 : 1.4;
          a.laneOffset += push;
          b.laneOffset -= push;
          a.speedMs *= 0.96;
          b.speedMs *= 0.96;
        }
      }
    }

    // Projectiles update & rocket smoke trail + hit detection
    for (let i = projectiles.length - 1; i >= 0; i--) {
      const p = projectiles[i];
      p.ttl -= dt;
      p.dist += p.speedMs * dt;
      p.mesh.position.set(roadCenterX(p.dist) + p.laneOffset, roadElevationY(p.dist) + 1.3, -p.dist);
      if (p.kind === 'ROCKET' && Math.random() < 0.7) {
        spawnSmokeOrSpark(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z + 0.8, false, 0xfdba74);
      }

      let hit = false;
      // Check hit against obstacles
      for (let k = 0; k < obstacles.length; k++) {
        const ob = obstacles[k];
        if (!ob.destroyed && ob.type !== 'OIL' && ob.type !== 'BOOST') {
          if (Math.abs(p.dist - ob.dist) < 2.8 && Math.abs(p.laneOffset - ob.laneOffset) < ob.radius + 0.8) {
            hit = true;
            ob.hp -= p.damage;
            spawnSmokeOrSpark(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, true, 0xfef08a);
            if (ob.hp <= 0 || p.kind === 'ROCKET') {
              ob.destroyed = true;
              ob.mesh.visible = false;
              if (ob.type === 'BARREL' || p.kind === 'ROCKET') {
                spawnExplosion(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, 5.8);
              }
            }
            break;
          }
        }
      }

      // Check hit against rival racers
      if (!hit) {
        for (let rIdx = 0; rIdx < racers.length; rIdx++) {
          const r = racers[rIdx];
          if (r.id === p.ownerId) continue;
          const hitRadius = p.kind === 'ROCKET' ? 3.2 : 1.8;
          if (Math.abs(p.dist - r.dist) < 3.6 && Math.abs(p.laneOffset - r.laneOffset) < hitRadius) {
            hit = true;
            spawnSmokeOrSpark(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, true, 0xf97316);
            if (p.kind === 'ROCKET') {
              spawnExplosion(p.mesh.position.x, p.mesh.position.y, p.mesh.position.z, 6.2);
              // Splash damage to nearby racers
              racers.forEach(function (other) {
                if (other.id !== p.ownerId && Math.abs(other.dist - r.dist) < 10 && Math.abs(other.laneOffset - r.laneOffset) < 6) {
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

    // Update Pooled Explosions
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

    // Update Pooled Nitro Trail Particles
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

    // Update GPU 3D Nitro Particle Cloud, Shockwave Rings & 2D HUD Particle Canvas
    if (window.NitroParticleSystem) {
      window.NitroParticleSystem.update(dt);
    }

    // Update Pooled Smoke & Combat Sparks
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

    // Update world road segments & car transforms
    const me = racers[0];
    if (me) {
      updateRoadMeshes(me.dist);
      updateRacerTransforms(dt, me.speedMs);
      updateCamera(dt);
      updateRaceHud(me);
      if (window.RacingAudio) {
        window.RacingAudio.updateEngineRpm(me.speedMs * 3.6, input.nitro || me.boostTimer > 0);
      }

      // Broadcast multiplayer telemetry when Online or Bluetooth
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
      const hd = playerDist + 320;
      horizonSunGroup.position.set(roadCenterX(hd), roadElevationY(hd) + 32, -hd);
    }
  }

  function updateRacerTransforms(dt, playerSpeed) {
    racers.forEach(function (r) {
      const cx = roadCenterX(r.dist) + r.laneOffset;
      const cy = roadElevationY(r.dist);
      const yaw = -Math.atan(roadSlopeDerivX(r.dist));
      const pitch = Math.atan(roadSlopeDerivY(r.dist));

      r.mesh.group.position.set(cx, cy, -r.dist);
      r.mesh.group.rotation.y = yaw + (r.spinTimer > 0 ? r.spinTimer * 9 : (-r.latVel * 0.018 - (r.driftSlip || 0)));
      r.mesh.group.rotation.x = pitch;

      // Suspension body roll & drift chassis lean + wheel spin
      r.mesh.chassis.rotation.z = -(r.latVel * 0.012 + (r.driftSlip || 0) * 0.16);
      r.mesh.wheels.forEach(function (w) {
        w.rotation.x -= (r.speedMs * dt) * 1.4;
      });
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

    // Dynamic 'drift-cam' perspective state: tilts horizon, swings slightly outside the drift arc,
    // and leads the look-ahead toward the corner apex to heighten the sensation of speed.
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

    // Hide local car mesh in cockpit to keep windshield clean
    me.mesh.chassis.visible = camMode !== 'COCKPIT';
    camera.up.set(0, 1, 0);

    if (camMode === 'CHASE') {
      const back = 8.4 + Math.min(2.2, (me.speedMs * 3.6) / 140) - (absDrift * 0.55);
      const tx = carX + Math.sin(yaw) * back + rightX * driftCamLatOffset;
      const tz = carZ + Math.cos(yaw) * back + rightZ * driftCamLatOffset;
      const ty = carY + 3.6 - (absDrift * 0.26);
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
      camera.position.set(tx, carY + 1.55, tz);
      const lookAhead = 35;
      camera.lookAt(
        roadCenterX(me.dist + lookAhead) + driftCamYawLead,
        roadElevationY(me.dist + lookAhead) + 1.1,
        -(me.dist + lookAhead)
      );
    } else if (camMode === 'COCKPIT') {
      camera.position.set(carX, carY + 1.38, carZ + 0.15);
      const lookAhead = 32;
      camera.lookAt(
        roadCenterX(me.dist + lookAhead) + driftCamYawLead,
        roadElevationY(me.dist + lookAhead) + 1.25,
        -(me.dist + lookAhead)
      );
    } else { // DRONE aerial cam
      const tx = carX + Math.sin(yaw) * 14 + rightX * driftCamLatOffset;
      const tz = carZ + Math.cos(yaw) * 14 + rightZ * driftCamLatOffset;
      camTargetVec.set(tx, carY + 18.5, tz);
      camera.position.lerp(camTargetVec, Math.min(1, 8 * dt));
      const lookAhead = 26;
      camera.lookAt(
        roadCenterX(me.dist + lookAhead) + driftCamYawLead,
        roadElevationY(me.dist + lookAhead) + 0.5,
        -(me.dist + lookAhead)
      );
    }

    // Apply smooth Dutch-angle drift-cam bank roll around the camera's forward viewing axis
    if (Math.abs(driftCamRoll) > 0.0004) {
      camera.rotateZ(driftCamRoll);
    }

    // Dynamic Nitro + Drift FOV punch (extra flare kick on ignition) + impact camera micro-shake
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

    // Critical Damage (<30% HP) pulsing red HUD overlay & stat box alert
    const isCritical = phase === 'RACING' && me.hp > 0 && me.hp < 30;
    setOverlayActive('critical-damage-overlay', isCritical);
    setOverlayActive('hud-hp-box', isCritical, 'crit-pulse');

    // Nitro speed-lines overlay & Nitro button boost glow
    const isBoosting = phase === 'RACING' && !!me.isBoosting;
    setOverlayActive('nitro-speed-overlay', isBoosting);
    setOverlayActive('btn-nitro', isBoosting, 'boosting');

    // Live 6-racer progress bar dots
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

    // Drift HUD Pill indicator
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

    // Weapon Cooldown Ring Overlays for Gun & Launcher HUD buttons
    updateWeaponCooldownRings(me);

    // Real-time curved highway track minimap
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
    const gunLocked = isNoGun(me.gunId);
    const gunSpec = GUN_SPECS[me.gunId] || GUN_SPECS.NONE;
    const gunTotal = me.gunCooldownTotal || gunSpec.cooldown;
    const isPlasma = me.gunId === 'car_gun_plasma';
    updateSingleCooldownRing(
      'btn-fire-gun',
      'gun-cooldown-ring',
      'gun-cooldown-text',
      me.gunCooldown,
      gunTotal,
      gunLocked,
      'gunWasCooling',
      isPlasma ? '#38bdf8' : '#fbbf24',
      isPlasma ? 'rgba(56, 189, 248, 0.95)' : 'rgba(251, 191, 36, 0.95)'
    );

    const launcherLocked = isNoLauncher(me.launcherId);
    const launcherSpec = LAUNCHER_SPECS[me.launcherId] || LAUNCHER_SPECS.NONE;
    const launcherTotal = me.rocketCooldownTotal || launcherSpec.cooldown;
    updateSingleCooldownRing(
      'btn-fire-rocket',
      'launcher-cooldown-ring',
      'launcher-cooldown-text',
      me.rocketCooldown,
      launcherTotal,
      launcherLocked,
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
    if (now - lastMinimapRenderTime < 40) return; // 25Hz smooth radar without 60Hz canvas overhead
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

    // Radar range: -65m behind player up to +235m ahead (total 300m curved highway window)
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

    // Draw curved highway ribbon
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

    // Highway neon edge border
    ctx2d.strokeStyle = 'rgba(56, 189, 248, 0.55)';
    ctx2d.lineWidth = 24;
    ctx2d.globalCompositeOperation = 'destination-over';
    ctx2d.stroke();
    ctx2d.globalCompositeOperation = 'source-over';

    // Center dashed line
    ctx2d.save();
    ctx2d.setLineDash([4, 5]);
    ctx2d.strokeStyle = 'rgba(253, 224, 71, 0.55)';
    ctx2d.lineWidth = 1.3;
    ctx2d.stroke();
    ctx2d.restore();

    // Finish line marker if within radar window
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

    // Draw other 5 racers (clamped cleanly at radar edge if out of 300m window)
    racers.forEach(function (r, idx) {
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

    // Draw Player Chevron at current highway position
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
    el.addEventListener('pointerleave', up);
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
    config = Object.assign({}, config, bootCfg || {});
    if (!renderer) {
      initThree();
      bindControls();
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

    // Auto-start immediately if launched straight into Online or Tournament match
    if (config.mode === 'ONLINE' || config.mode === 'TOURNAMENT') {
      startRace(config.mode);
    }
  }

  function updateHostLoadout(nextCfg) {
    config = Object.assign({}, config, nextCfg || {});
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
