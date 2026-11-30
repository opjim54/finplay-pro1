/**
 * Apex Fury 3D — High-Performance Pooled Multi-Layer Nitro Particle System (60 FPS Mobile)
 * Combines:
 *  1) Zero-allocation pooled 3D GPU-accelerated additive plasma/spark/ember cloud (THREE.Points)
 *  2) Zero-allocation pooled expanding 3D cyan-gold afterburner shockwave rings on Nitro ignition
 *  3) Full-screen 2D additive HUD particle canvas (button-press spark burst + hyperspace speed motes)
 */
window.NitroParticleSystem = (function () {
  'use strict';

  const MAX_3D_PARTICLES = 240;
  const MAX_SHOCKWAVES = 6;
  const MAX_HUD_PARTICLES = 120;

  let sceneRef = null;
  let pointsMesh = null;
  let pointsGeo = null;
  let glowTexture = null;

  // 3D particle parallel typed arrays & metadata (zero GC in render loop)
  let positions = null;
  let colors = null;
  let particles3D = [];
  let writeCursor = 0;
  let active3DCount = 0;

  // Pre-allocated 3D ignition shockwave ring pool (zero per-frame Material/Mesh allocation)
  let shockwaveGeo = null;
  let shockwavePool = [];
  let shockwaveCursor = 0;

  // 2D Screen-space HUD particle layer
  let hudCanvas = null;
  let hudCtx = null;
  let hudWidth = 0;
  let hudHeight = 0;
  let hudParticles = [];
  let hudRings = [];
  let hudFlashAlpha = 0;
  let hudWasCleared = true;

  function createPlasmaGlowTexture() {
    const size = 48;
    const c = document.createElement('canvas');
    c.width = size;
    c.height = size;
    const ctx = c.getContext('2d');
    if (ctx) {
      const grad = ctx.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2);
      grad.addColorStop(0.0, 'rgba(255, 255, 255, 1.0)');
      grad.addColorStop(0.28, 'rgba(186, 230, 253, 0.95)');
      grad.addColorStop(0.6, 'rgba(56, 189, 248, 0.45)');
      grad.addColorStop(1.0, 'rgba(14, 165, 233, 0.0)');
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, size, size);
    }
    const tex = new THREE.CanvasTexture(c);
    tex.needsUpdate = true;
    return tex;
  }

  function init(scene, hudCanvasId) {
    sceneRef = scene;

    // 1. Setup pre-allocated 3D Points pool
    positions = new Float32Array(MAX_3D_PARTICLES * 3);
    colors = new Float32Array(MAX_3D_PARTICLES * 3);
    particles3D = new Array(MAX_3D_PARTICLES);
    for (let i = 0; i < MAX_3D_PARTICLES; i++) {
      positions[i * 3] = 0;
      positions[i * 3 + 1] = -9999;
      positions[i * 3 + 2] = 0;
      colors[i * 3] = 0;
      colors[i * 3 + 1] = 0;
      colors[i * 3 + 2] = 0;
      particles3D[i] = {
        active: false,
        x: 0, y: -9999, z: 0,
        vx: 0, vy: 0, vz: 0,
        age: 0, maxAge: 0.3,
        r0: 0.9, g0: 0.98, b0: 1.0,
        r1: 0.05, g1: 0.65, b1: 0.91,
        swirl: 0
      };
    }

    pointsGeo = new THREE.BufferGeometry();
    pointsGeo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
    pointsGeo.setAttribute('color', new THREE.BufferAttribute(colors, 3));

    glowTexture = createPlasmaGlowTexture();
    const pointsMat = new THREE.PointsMaterial({
      size: 1.45,
      map: glowTexture,
      vertexColors: true,
      transparent: true,
      opacity: 0.95,
      blending: THREE.AdditiveBlending,
      depthWrite: false,
      sizeAttenuation: true
    });

    pointsMesh = new THREE.Points(pointsGeo, pointsMat);
    pointsMesh.frustumCulled = false;
    sceneRef.add(pointsMesh);

    // 2. Pre-allocated pool for expanding ignition shockwaves (zero GC, zero shader recompile)
    shockwaveGeo = new THREE.TorusGeometry(0.95, 0.12, 6, 18);
    shockwavePool = [];
    for (let i = 0; i < MAX_SHOCKWAVES; i++) {
      const mat = new THREE.MeshBasicMaterial({
        color: i % 2 === 0 ? 0x38bdf8 : 0xfef08a,
        transparent: true,
        opacity: 0.9,
        blending: THREE.AdditiveBlending,
        depthWrite: false,
        side: THREE.DoubleSide
      });
      const mesh = new THREE.Mesh(shockwaveGeo, mat);
      mesh.visible = false;
      sceneRef.add(mesh);
      shockwavePool.push({
        active: false,
        mesh: mesh,
        vx: 0,
        vz: 0,
        age: 0,
        maxAge: 0.34
      });
    }

    // 3. Setup 2D HUD particle canvas (capped DPR for crisp 60fps on Android WebView)
    hudCanvas = document.getElementById(hudCanvasId || 'nitro-hud-particles');
    if (hudCanvas) {
      hudCtx = hudCanvas.getContext('2d', { alpha: true });
      resize();
    }
  }

  function resize() {
    if (!hudCanvas) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 1.35);
    hudWidth = window.innerWidth;
    hudHeight = window.innerHeight;
    hudCanvas.width = Math.max(1, Math.floor(hudWidth * dpr));
    hudCanvas.height = Math.max(1, Math.floor(hudHeight * dpr));
    if (hudCtx) {
      hudCtx.setTransform(dpr, 0, 0, dpr, 0, 0);
    }
  }

  function spawn3DParticle(x, y, z, vx, vy, vz, maxAge, r0, g0, b0, r1, g1, b1, swirl) {
    if (!pointsGeo) return;
    const idx = writeCursor;
    writeCursor = (writeCursor + 1) % MAX_3D_PARTICLES;
    const p = particles3D[idx];
    if (!p.active) active3DCount++;
    p.active = true;
    p.x = x;
    p.y = y;
    p.z = z;
    p.vx = vx;
    p.vy = vy;
    p.vz = vz;
    p.age = 0;
    p.maxAge = maxAge;
    p.r0 = r0; p.g0 = g0; p.b0 = b0;
    p.r1 = r1; p.g1 = g1; p.b1 = b1;
    p.swirl = swirl || 0;

    const i3 = idx * 3;
    positions[i3] = x;
    positions[i3 + 1] = y;
    positions[i3 + 2] = z;
    colors[i3] = r0;
    colors[i3 + 1] = g0;
    colors[i3 + 2] = b0;
  }

  function spawnShockwaveRing(x, y, z, yaw, pitch, colorHex) {
    if (!shockwavePool.length) return;
    const sw = shockwavePool[shockwaveCursor];
    shockwaveCursor = (shockwaveCursor + 1) % shockwavePool.length;
    sw.active = true;
    sw.age = 0;
    sw.maxAge = 0.34;
    sw.vx = Math.sin(yaw) * 14;
    sw.vz = Math.cos(yaw) * 14;
    sw.mesh.material.color.setHex(colorHex || 0x38bdf8);
    sw.mesh.material.opacity = 0.92;
    sw.mesh.position.set(x, y, z);
    sw.mesh.rotation.set(pitch, yaw, 0);
    sw.mesh.scale.set(0.35, 0.35, 0.35);
    sw.mesh.visible = true;
  }

  /**
   * Fires a dramatic 3D + 2D visual ignition blast the instant the player hits Nitro.
   */
  function triggerIgnitionBurst(worldPos, yaw, pitch, speedMs, isPlayer) {
    if (!worldPos) return;
    const sinY = Math.sin(yaw);
    const cosY = Math.cos(yaw);
    const backDist = 2.65;
    const baseX = worldPos.x + sinY * backDist;
    const baseY = worldPos.y + 0.48;
    const baseZ = worldPos.z + cosY * backDist;

    spawnShockwaveRing(baseX, baseY, baseZ, yaw, pitch, 0x38bdf8);
    if (isPlayer) {
      spawnShockwaveRing(baseX + sinY * 0.45, baseY, baseZ + cosY * 0.45, yaw, pitch, 0xfef08a);
    }

    const count = isPlayer ? 24 : 10;
    const jetBase = Math.max(18, (speedMs || 45) * 0.45);
    for (let i = 0; i < count; i++) {
      const latOff = (i % 2 === 0 ? -0.46 : 0.46) + (Math.random() - 0.5) * 0.14;
      const px = worldPos.x + cosY * latOff + sinY * (2.5 + Math.random() * 0.3);
      const pz = worldPos.z - sinY * latOff + cosY * (2.5 + Math.random() * 0.3);
      const py = worldPos.y + 0.44 + (Math.random() - 0.5) * 0.18;

      const angle = (Math.PI * 2 * i) / count + (Math.random() - 0.5) * 0.35;
      const spread = 3.0 + Math.random() * 6.0;
      const backward = jetBase + Math.random() * 14;

      const vx = sinY * backward + Math.cos(angle) * spread;
      const vy = 0.7 + Math.sin(angle) * (spread * 0.5) + Math.random() * 1.2;
      const vz = cosY * backward + Math.sin(angle) * (spread * 0.4);

      const roll = Math.random();
      if (roll < 0.45) {
        spawn3DParticle(px, py, pz, vx, vy, vz, 0.26 + Math.random() * 0.18, 0.96, 0.99, 1.0, 0.06, 0.65, 0.95, 1.3);
      } else if (roll < 0.78) {
        spawn3DParticle(px, py, pz, vx, vy, vz, 0.30 + Math.random() * 0.18, 0.52, 0.86, 1.0, 0.45, 0.28, 0.98, -1.8);
      } else {
        spawn3DParticle(px, py, pz, vx, vy, vz, 0.34 + Math.random() * 0.2, 1.0, 0.92, 0.45, 0.98, 0.38, 0.08, 2.2);
      }
    }

    if (isPlayer) {
      triggerHudButtonBurst();
    }
  }

  /**
   * Emits a continuous high-density twin-exhaust plasma stream while Nitro is active.
   */
  function emitExhaustStream(worldPos, yaw, pitch, speedMs, isPlayer) {
    if (!worldPos) return;
    const sinY = Math.sin(yaw);
    const cosY = Math.cos(yaw);
    const jetSpeed = Math.max(16, (speedMs || 50) * 0.36);
    const perPipe = isPlayer ? 3 : 1;

    for (let side = 0; side < 2; side++) {
      const latOff = side === 0 ? -0.46 : 0.46;
      for (let i = 0; i < perPipe; i++) {
        const backDist = 2.6 + Math.random() * 0.6;
        const px = worldPos.x + cosY * latOff + sinY * backDist;
        const pz = worldPos.z - sinY * latOff + cosY * backDist;
        const py = worldPos.y + 0.45 + (Math.random() - 0.5) * 0.16;

        const sideSpread = (Math.random() - 0.5) * 2.4;
        const vx = sinY * (jetSpeed + Math.random() * 9) + cosY * sideSpread;
        const vy = 0.35 + (Math.random() - 0.35) * 1.6;
        const vz = cosY * (jetSpeed + Math.random() * 9) - sinY * sideSpread;

        const kind = Math.random();
        if (kind < 0.56) {
          spawn3DParticle(px, py, pz, vx, vy, vz, 0.22 + Math.random() * 0.14, 0.92, 0.98, 1.0, 0.08, 0.58, 0.96, (latOff < 0 ? 1 : -1) * 1.6);
        } else if (kind < 0.85) {
          spawn3DParticle(px, py, pz, vx, vy, vz, 0.25 + Math.random() * 0.15, 0.28, 0.78, 1.0, 0.51, 0.35, 0.98, (latOff < 0 ? -1 : 1) * 1.8);
        } else {
          spawn3DParticle(px, py, pz, vx * 1.1, vy + 0.6, vz * 1.1, 0.26 + Math.random() * 0.16, 1.0, 0.85, 0.36, 0.98, 0.42, 0.06, 0);
        }
      }
    }

    if (isPlayer) {
      emitHudWarpStreaks();
    }
  }

  function triggerHudButtonBurst() {
    if (!hudCanvas || hudWidth <= 0 || hudHeight <= 0) return;
    hudFlashAlpha = 0.36;

    let cx = hudWidth - 52;
    let cy = hudHeight - 52;
    const btn = document.getElementById('btn-nitro');
    if (btn) {
      const rect = btn.getBoundingClientRect();
      if (rect.width > 0 && rect.height > 0) {
        cx = rect.left + rect.width * 0.5;
        cy = rect.top + rect.height * 0.5;
      }
    }

    hudRings.push({ x: cx, y: cy, radius: 24, maxRadius: 112, age: 0, maxAge: 0.36, color: '#38bdf8' });
    hudRings.push({ x: cx, y: cy, radius: 16, maxRadius: 80, age: 0, maxAge: 0.26, color: '#fde047' });

    for (let i = 0; i < 20; i++) {
      if (hudParticles.length >= MAX_HUD_PARTICLES) hudParticles.shift();
      const ang = (Math.PI * 2 * i) / 20 + (Math.random() - 0.5) * 0.25;
      const spd = 140 + Math.random() * 260;
      const palette = i % 4 === 0 ? '#fef08a' : (i % 3 === 0 ? '#818cf8' : '#38bdf8');
      hudParticles.push({
        kind: 'SPARK',
        x: cx + Math.cos(ang) * 14,
        y: cy + Math.sin(ang) * 14,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd,
        size: 2.5 + Math.random() * 3.0,
        age: 0,
        maxAge: 0.30 + Math.random() * 0.20,
        color: palette
      });
    }

    for (let k = 0; k < 10; k++) {
      spawnSingleWarpStreak(true);
    }
  }

  function spawnSingleWarpStreak(isBurst) {
    if (!hudCanvas || hudWidth <= 0 || hudHeight <= 0) return;
    if (hudParticles.length >= MAX_HUD_PARTICLES) hudParticles.shift();
    const ang = Math.random() * Math.PI * 2;
    const minDim = Math.min(hudWidth, hudHeight);
    const startDist = minDim * (0.26 + Math.random() * 0.16);
    const spd = (isBurst ? 760 : 560) + Math.random() * 380;
    const cx = hudWidth * 0.5;
    const cy = hudHeight * 0.5;
    hudParticles.push({
      kind: 'STREAK',
      x: cx + Math.cos(ang) * startDist,
      y: cy + Math.sin(ang) * startDist,
      vx: Math.cos(ang) * spd,
      vy: Math.sin(ang) * spd,
      len: (isBurst ? 34 : 20) + Math.random() * 30,
      size: 1.5 + Math.random() * 1.8,
      age: 0,
      maxAge: 0.20 + Math.random() * 0.15,
      color: Math.random() < 0.25 ? '#fde68a' : (Math.random() < 0.65 ? '#38bdf8' : '#e0f2fe')
    });
  }

  function emitHudWarpStreaks() {
    for (let i = 0; i < 2; i++) {
      spawnSingleWarpStreak(false);
    }
  }

  function update(dt) {
    // 1. Update 3D GPU particle cloud (skip GPU buffer upload when idle!)
    if (pointsGeo && active3DCount > 0) {
      let remaining = 0;
      const dampX = Math.pow(0.32, dt);
      const dampZ = Math.pow(0.38, dt);
      for (let i = 0; i < MAX_3D_PARTICLES; i++) {
        const p = particles3D[i];
        if (!p.active) continue;
        p.age += dt;
        const i3 = i * 3;
        if (p.age >= p.maxAge) {
          p.active = false;
          positions[i3 + 1] = -9999;
          colors[i3] = 0;
          colors[i3 + 1] = 0;
          colors[i3 + 2] = 0;
          continue;
        }
        remaining++;
        const t = p.age / p.maxAge;
        const fade = (1 - t) * (1 - t * 0.4);
        if (p.swirl !== 0) {
          const swirlAmp = p.swirl * dt;
          p.vx += Math.cos(p.age * 16) * swirlAmp;
          p.vy += Math.sin(p.age * 16) * swirlAmp * 0.45;
        }
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.z += p.vz * dt;
        p.vx *= dampX;
        p.vz *= dampZ;

        positions[i3] = p.x;
        positions[i3 + 1] = p.y;
        positions[i3 + 2] = p.z;

        colors[i3] = (p.r0 + (p.r1 - p.r0) * t) * fade;
        colors[i3 + 1] = (p.g0 + (p.g1 - p.g0) * t) * fade;
        colors[i3 + 2] = (p.b0 + (p.b1 - p.b0) * t) * fade;
      }
      active3DCount = remaining;
      pointsGeo.attributes.position.needsUpdate = true;
      pointsGeo.attributes.color.needsUpdate = true;
    }

    // 2. Update pooled 3D shockwave rings
    for (let i = 0; i < shockwavePool.length; i++) {
      const sw = shockwavePool[i];
      if (!sw.active) continue;
      sw.age += dt;
      const t = sw.age / sw.maxAge;
      if (t >= 1) {
        sw.active = false;
        sw.mesh.visible = false;
      } else {
        const sc = 0.35 + t * 3.1;
        sw.mesh.scale.set(sc, sc, sc * 0.65);
        sw.mesh.position.x += sw.vx * dt;
        sw.mesh.position.z += sw.vz * dt;
        sw.mesh.material.opacity = Math.max(0, 0.92 * (1 - t) * (1 - t));
      }
    }

    // 3. Update & render 2D HUD particle canvas
    updateAndRenderHud(dt);
  }

  function updateAndRenderHud(dt) {
    if (!hudCtx || !hudCanvas) return;
    if (hudFlashAlpha <= 0.005 && hudParticles.length === 0 && hudRings.length === 0) {
      if (!hudWasCleared) {
        hudCtx.clearRect(0, 0, hudWidth, hudHeight);
        hudWasCleared = true;
      }
      return;
    }

    hudWasCleared = false;
    hudCtx.clearRect(0, 0, hudWidth, hudHeight);
    hudCtx.save();
    hudCtx.globalCompositeOperation = 'lighter';

    if (hudFlashAlpha > 0.005) {
      const grad = hudCtx.createRadialGradient(
        hudWidth * 0.5, hudHeight * 0.5, Math.min(hudWidth, hudHeight) * 0.25,
        hudWidth * 0.5, hudHeight * 0.5, Math.max(hudWidth, hudHeight) * 0.72
      );
      grad.addColorStop(0, 'rgba(56, 189, 248, 0)');
      grad.addColorStop(0.74, 'rgba(56, 189, 248, ' + (hudFlashAlpha * 0.42).toFixed(3) + ')');
      grad.addColorStop(1, 'rgba(125, 211, 252, ' + hudFlashAlpha.toFixed(3) + ')');
      hudCtx.fillStyle = grad;
      hudCtx.fillRect(0, 0, hudWidth, hudHeight);
      hudFlashAlpha = Math.max(0, hudFlashAlpha - dt * 1.75);
    }

    for (let i = hudRings.length - 1; i >= 0; i--) {
      const ring = hudRings[i];
      ring.age += dt;
      const t = ring.age / ring.maxAge;
      if (t >= 1) {
        hudRings.splice(i, 1);
        continue;
      }
      const r = ring.radius + (ring.maxRadius - ring.radius) * (1 - Math.pow(1 - t, 3));
      hudCtx.beginPath();
      hudCtx.arc(ring.x, ring.y, r, 0, Math.PI * 2);
      hudCtx.strokeStyle = ring.color;
      hudCtx.globalAlpha = Math.max(0, (1 - t) * 0.85);
      hudCtx.lineWidth = Math.max(1.2, 4.2 * (1 - t));
      hudCtx.stroke();
    }

    hudCtx.lineCap = 'round';
    const sparkDrag = Math.pow(0.18, dt);
    for (let i = hudParticles.length - 1; i >= 0; i--) {
      const hp = hudParticles[i];
      hp.age += dt;
      const t = hp.age / hp.maxAge;
      if (t >= 1) {
        hudParticles.splice(i, 1);
        continue;
      }
      hp.x += hp.vx * dt;
      hp.y += hp.vy * dt;

      hudCtx.globalAlpha = Math.max(0, 1 - t);
      if (hp.kind === 'STREAK') {
        const mag = Math.hypot(hp.vx, hp.vy) || 1;
        const dx = (hp.vx / mag) * hp.len * (0.6 + t * 0.9);
        const dy = (hp.vy / mag) * hp.len * (0.6 + t * 0.9);
        hudCtx.beginPath();
        hudCtx.moveTo(hp.x, hp.y);
        hudCtx.lineTo(hp.x - dx, hp.y - dy);
        hudCtx.strokeStyle = hp.color;
        hudCtx.lineWidth = hp.size;
        hudCtx.stroke();
      } else {
        hp.vx *= sparkDrag;
        hp.vy *= sparkDrag;
        hudCtx.beginPath();
        hudCtx.arc(hp.x, hp.y, Math.max(0.8, hp.size * (1 - t * 0.55)), 0, Math.PI * 2);
        hudCtx.fillStyle = hp.color;
        hudCtx.fill();
      }
    }

    hudCtx.restore();
  }

  function clear() {
    if (pointsGeo) {
      for (let i = 0; i < MAX_3D_PARTICLES; i++) {
        particles3D[i].active = false;
        const i3 = i * 3;
        positions[i3 + 1] = -9999;
        colors[i3] = 0;
        colors[i3 + 1] = 0;
        colors[i3 + 2] = 0;
      }
      active3DCount = 0;
      pointsGeo.attributes.position.needsUpdate = true;
      pointsGeo.attributes.color.needsUpdate = true;
    }

    for (let i = 0; i < shockwavePool.length; i++) {
      shockwavePool[i].active = false;
      shockwavePool[i].mesh.visible = false;
    }

    hudParticles = [];
    hudRings = [];
    hudFlashAlpha = 0;
    if (hudCtx && hudCanvas) {
      hudCtx.clearRect(0, 0, hudWidth, hudHeight);
      hudWasCleared = true;
    }
  }

  return {
    init: init,
    resize: resize,
    triggerIgnitionBurst: triggerIgnitionBurst,
    emitExhaustStream: emitExhaustStream,
    triggerHudButtonBurst: triggerHudButtonBurst,
    update: update,
    clear: clear
  };
})();
