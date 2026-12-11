/**
 * WebAudio Procedural Motorsport, Per-Vehicle Engine & Combat Sound Engine for Apex Fury 3D
 */
window.RacingAudio = (function () {
  'use strict';

  let ctx = null;
  let enabled = true;

  // Engine synth nodes
  let engineOsc = null;
  let engineSubOsc = null;
  let engineHarmOsc = null;
  let engineFilter = null;
  let engineGain = null;
  let engineProfile = null;
  let noiseBuffer = null;

  // Continuous tire/gravel loop
  let tireSource = null;
  let tireFilter = null;
  let tireGain = null;

  const VEHICLE_PROFILES = {
    HYPERCAR: { baseHz: 62, maxHz: 215, oscType: 'sawtooth', subType: 'sawtooth', subRatio: 1.5, lpfBase: 520, lpfMax: 1950, gain: 0.048 },
    MUSCLE:   { baseHz: 42, maxHz: 146, oscType: 'sawtooth', subType: 'square',   subRatio: 0.5, lpfBase: 340, lpfMax: 1220, gain: 0.056 },
    SPORT:    { baseHz: 52, maxHz: 178, oscType: 'sawtooth', subType: 'triangle', subRatio: 0.5, lpfBase: 440, lpfMax: 1600, gain: 0.046 },
    OFFROAD:  { baseHz: 45, maxHz: 150, oscType: 'sawtooth', subType: 'triangle', subRatio: 0.5, lpfBase: 360, lpfMax: 1180, gain: 0.052 },
    HEAVY:    { baseHz: 31, maxHz: 96,  oscType: 'sawtooth', subType: 'square',   subRatio: 0.5, lpfBase: 220, lpfMax: 680,  gain: 0.062 }
  };

  function getProfileForVehicle(bodyId) {
    const id = String(bodyId || '').toLowerCase();
    if (id.indexOf('apex') !== -1) return VEHICLE_PROFILES.HYPERCAR;
    if (id.indexOf('shadow') !== -1) return VEHICLE_PROFILES.MUSCLE;
    if (id.indexOf('dozer') !== -1 || id.indexOf('hauler') !== -1 || id.indexOf('timber') !== -1 || id.indexOf('semi') !== -1) {
      return VEHICLE_PROFILES.HEAVY;
    }
    if (id.indexOf('trailblazer') !== -1 || id.indexOf('raptor') !== -1 || id.indexOf('titan') !== -1) {
      return VEHICLE_PROFILES.OFFROAD;
    }
    return VEHICLE_PROFILES.SPORT;
  }

  function ensureCtx() {
    if (!enabled) return null;
    if (!ctx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (AC) ctx = new AC();
    }
    if (ctx && ctx.state === 'suspended') {
      ctx.resume().catch(function () {});
    }
    if (ctx && !noiseBuffer) {
      const len = Math.floor(ctx.sampleRate * 1.2);
      noiseBuffer = ctx.createBuffer(1, len, ctx.sampleRate);
      const data = noiseBuffer.getChannelData(0);
      for (let i = 0; i < len; i++) {
        data[i] = Math.random() * 2 - 1;
      }
    }
    return ctx;
  }

  function installAutoUnlock() {
    const unlock = function () {
      if (enabled) ensureCtx();
    };
    window.addEventListener('pointerdown', unlock, { passive: true });
    window.addEventListener('touchstart', unlock, { passive: true });
    window.addEventListener('keydown', unlock, { passive: true });
  }
  installAutoUnlock();

  function startEngine(vehicleId) {
    const c = ensureCtx();
    if (!c) return;
    if (engineOsc) stopEngine();

    engineProfile = getProfileForVehicle(vehicleId);
    engineOsc = c.createOscillator();
    engineSubOsc = c.createOscillator();
    engineHarmOsc = c.createOscillator();
    engineFilter = c.createBiquadFilter();
    engineGain = c.createGain();

    engineFilter.type = 'lowpass';
    engineFilter.Q.value = 2.2;
    engineFilter.frequency.value = engineProfile.lpfBase;

    engineOsc.type = engineProfile.oscType;
    engineOsc.frequency.value = engineProfile.baseHz;
    engineSubOsc.type = engineProfile.subType;
    engineSubOsc.frequency.value = engineProfile.baseHz * engineProfile.subRatio;
    engineHarmOsc.type = 'triangle';
    engineHarmOsc.frequency.value = engineProfile.baseHz * 2.0;

    engineGain.gain.value = 0.018;

    engineOsc.connect(engineFilter);
    engineSubOsc.connect(engineFilter);
    engineHarmOsc.connect(engineFilter);
    engineFilter.connect(engineGain);
    engineGain.connect(c.destination);

    engineOsc.start();
    engineSubOsc.start();
    engineHarmOsc.start();

    // Continuous surface/tire friction layer (silent unless drifting, braking, or off-road)
    if (noiseBuffer) {
      tireSource = c.createBufferSource();
      tireSource.buffer = noiseBuffer;
      tireSource.loop = true;
      tireFilter = c.createBiquadFilter();
      tireFilter.type = 'bandpass';
      tireFilter.frequency.value = 1100;
      tireFilter.Q.value = 2.4;
      tireGain = c.createGain();
      tireGain.gain.value = 0.0;
      tireSource.connect(tireFilter);
      tireFilter.connect(tireGain);
      tireGain.connect(c.destination);
      tireSource.start();
    }
  }

  function updateEngineRpm(speedKmh, isNitro, rpmRatio, gear, isBraking, isDrifting, biomeId) {
    if (!enabled || !engineOsc || !ctx) return;
    const p = engineProfile || VEHICLE_PROFILES.SPORT;
    const spdNorm = Math.min(1.0, Math.max(0, speedKmh / 240));
    const rpm = typeof rpmRatio === 'number' ? Math.max(0.15, Math.min(1.15, rpmRatio)) : Math.max(0.18, spdNorm);

    const nitroPitchBoost = isNitro ? 1.18 : 1.0;
    const targetFreq = (p.baseHz + (p.maxHz - p.baseHz) * rpm) * nitroPitchBoost;
    const t = ctx.currentTime;

    engineOsc.frequency.setTargetAtTime(targetFreq, t, 0.045);
    if (engineSubOsc) {
      engineSubOsc.frequency.setTargetAtTime(targetFreq * p.subRatio, t, 0.045);
    }
    if (engineHarmOsc) {
      engineHarmOsc.frequency.setTargetAtTime(targetFreq * (isNitro ? 2.04 : 1.98), t, 0.05);
    }
    if (engineFilter) {
      const lpfTarget = p.lpfBase + (p.lpfMax - p.lpfBase) * rpm + (isNitro ? 420 : 0);
      engineFilter.frequency.setTargetAtTime(lpfTarget, t, 0.055);
    }
    if (engineGain) {
      const targetVol = speedKmh > 3 ? (p.gain * (0.65 + 0.45 * rpm) + (isNitro ? 0.018 : 0)) : 0.016;
      engineGain.gain.setTargetAtTime(targetVol, t, 0.06);
    }

    // Tire screech on asphalt vs gravel/dirt rumble on off-road
    if (tireGain && tireFilter) {
      let slipVol = 0.0;
      let centerHz = 1400;
      if (isDrifting && speedKmh > 45) {
        slipVol = biomeId === 'OFFROAD' ? 0.045 : 0.058;
        centerHz = biomeId === 'OFFROAD' ? 640 : 1550;
      } else if (isBraking && speedKmh > 65) {
        slipVol = 0.036;
        centerHz = 1280;
      } else if (biomeId === 'OFFROAD' && speedKmh > 35) {
        slipVol = 0.022 * Math.min(1, speedKmh / 140);
        centerHz = 420;
      }
      tireFilter.frequency.setTargetAtTime(centerHz, t, 0.06);
      tireGain.gain.setTargetAtTime(slipVol, t, 0.06);
    }
  }

  function playGearShift() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(160, now);
    osc.frequency.exponentialRampToValueAtTime(75, now + 0.075);
    g.gain.setValueAtTime(0.06, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.085);
    osc.connect(g);
    g.connect(c.destination);
    osc.start(now);
    osc.stop(now + 0.09);
  }

  function stopEngine() {
    try {
      if (engineOsc) { engineOsc.stop(); engineOsc.disconnect(); }
      if (engineSubOsc) { engineSubOsc.stop(); engineSubOsc.disconnect(); }
      if (engineHarmOsc) { engineHarmOsc.stop(); engineHarmOsc.disconnect(); }
      if (engineFilter) engineFilter.disconnect();
      if (engineGain) engineGain.disconnect();
      if (tireSource) { tireSource.stop(); tireSource.disconnect(); }
      if (tireFilter) tireFilter.disconnect();
      if (tireGain) tireGain.disconnect();
    } catch (_) {}
    engineOsc = null;
    engineSubOsc = null;
    engineHarmOsc = null;
    engineFilter = null;
    engineGain = null;
    tireSource = null;
    tireFilter = null;
    tireGain = null;
  }

  function playGunShot(isPlasma) {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = isPlasma ? 'sine' : 'sawtooth';
    osc.frequency.setValueAtTime(isPlasma ? 1040 : 480, now);
    osc.frequency.exponentialRampToValueAtTime(isPlasma ? 210 : 88, now + 0.085);
    g.gain.setValueAtTime(0.13, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
    osc.connect(g);
    g.connect(c.destination);
    osc.start(now);
    osc.stop(now + 0.095);

    if (!isPlasma && noiseBuffer) {
      const snap = c.createBufferSource();
      snap.buffer = noiseBuffer;
      const bp = c.createBiquadFilter();
      bp.type = 'highpass';
      bp.frequency.value = 1800;
      const sg = c.createGain();
      sg.gain.setValueAtTime(0.09, now);
      sg.gain.exponentialRampToValueAtTime(0.001, now + 0.045);
      snap.connect(bp);
      bp.connect(sg);
      sg.connect(c.destination);
      snap.start(now);
      snap.stop(now + 0.05);
    }
  }

  function playRocketLaunch() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(140, now);
    osc.frequency.exponentialRampToValueAtTime(580, now + 0.24);
    g.gain.setValueAtTime(0.16, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.28);
    osc.connect(g);
    g.connect(c.destination);
    osc.start(now);
    osc.stop(now + 0.29);

    if (noiseBuffer) {
      const whoosh = c.createBufferSource();
      whoosh.buffer = noiseBuffer;
      const bp = c.createBiquadFilter();
      bp.type = 'bandpass';
      bp.frequency.setValueAtTime(750, now);
      bp.frequency.exponentialRampToValueAtTime(2400, now + 0.26);
      const wg = c.createGain();
      wg.gain.setValueAtTime(0.15, now);
      wg.gain.exponentialRampToValueAtTime(0.001, now + 0.28);
      whoosh.connect(bp);
      bp.connect(wg);
      wg.connect(c.destination);
      whoosh.start(now);
      whoosh.stop(now + 0.29);
    }
  }

  function playExplosion() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;
    const sub = c.createOscillator();
    const sg = c.createGain();
    sub.type = 'sine';
    sub.frequency.setValueAtTime(115, now);
    sub.frequency.exponentialRampToValueAtTime(28, now + 0.34);
    sg.gain.setValueAtTime(0.28, now);
    sg.gain.exponentialRampToValueAtTime(0.001, now + 0.36);
    sub.connect(sg);
    sg.connect(c.destination);
    sub.start(now);
    sub.stop(now + 0.37);

    const bufferSize = Math.floor(c.sampleRate * 0.40);
    const buffer = c.createBuffer(1, bufferSize, c.sampleRate);
    const data = buffer.getChannelData(0);
    for (let i = 0; i < bufferSize; i++) {
      data[i] = (Math.random() * 2 - 1) * Math.exp(-i / (c.sampleRate * 0.11));
    }
    const noise = c.createBufferSource();
    noise.buffer = buffer;
    const filter = c.createBiquadFilter();
    filter.type = 'lowpass';
    filter.frequency.value = 380;
    const g = c.createGain();
    g.gain.setValueAtTime(0.32, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.40);
    noise.connect(filter);
    filter.connect(g);
    g.connect(c.destination);
    noise.start(now);
  }

  function playImpact() {
    playCrash(0.5);
  }

  function playCrash(intensity) {
    const c = ensureCtx();
    if (!c) return;
    const amp = Math.max(0.3, Math.min(1.0, intensity || 0.65));
    const now = c.currentTime;

    // Heavy body thud ("dhakka")
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(145 + amp * 55, now);
    osc.frequency.exponentialRampToValueAtTime(32, now + 0.21);
    g.gain.setValueAtTime(0.24 * amp, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.22);
    osc.connect(g);
    g.connect(c.destination);
    osc.start(now);
    osc.stop(now + 0.23);

    // Metallic crunch / scrape burst
    const dur = 0.16 + amp * 0.18;
    const bufLen = Math.floor(c.sampleRate * dur);
    const buf = c.createBuffer(1, bufLen, c.sampleRate);
    const ch = buf.getChannelData(0);
    for (let i = 0; i < bufLen; i++) {
      ch[i] = (Math.random() * 2 - 1) * Math.exp(-i / (c.sampleRate * 0.07));
    }
    const src = c.createBufferSource();
    src.buffer = buf;
    const bp = c.createBiquadFilter();
    bp.type = 'bandpass';
    bp.frequency.value = 920 + amp * 680;
    bp.Q.value = 1.1;
    const ng = c.createGain();
    ng.gain.setValueAtTime(0.26 * amp, now);
    ng.gain.exponentialRampToValueAtTime(0.001, now + dur);
    src.connect(bp);
    bp.connect(ng);
    ng.connect(c.destination);
    src.start(now);
  }

  function playWeaponDeploy() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(140, now);
    osc.frequency.exponentialRampToValueAtTime(520, now + 0.16);
    g.gain.setValueAtTime(0.09, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.18);
    osc.connect(g);
    g.connect(c.destination);
    osc.start(now);
    osc.stop(now + 0.19);
  }

  function playPurchase() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;
    [523.25, 659.25, 783.99].forEach(function (freq, idx) {
      const osc = c.createOscillator();
      const g = c.createGain();
      osc.type = 'sine';
      osc.frequency.value = freq;
      const t0 = now + idx * 0.055;
      g.gain.setValueAtTime(0.09, t0);
      g.gain.exponentialRampToValueAtTime(0.001, t0 + 0.14);
      osc.connect(g);
      g.connect(c.destination);
      osc.start(t0);
      osc.stop(t0 + 0.15);
    });
  }

  function playBeep(high) {
    const c = ensureCtx();
    if (!c) return;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'sine';
    osc.frequency.value = high ? 880 : 520;
    g.gain.setValueAtTime(0.12, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.16);
    osc.connect(g);
    g.connect(c.destination);
    osc.start();
    osc.stop(c.currentTime + 0.16);
  }

  function playDriftBoost() {
    const c = ensureCtx();
    if (!c) return;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(220, c.currentTime);
    osc.frequency.exponentialRampToValueAtTime(640, c.currentTime + 0.22);
    g.gain.setValueAtTime(0.11, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.24);
    osc.connect(g);
    g.connect(c.destination);
    osc.start();
    osc.stop(c.currentTime + 0.24);
  }

  function playBoostPad() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(340, now);
    osc.frequency.exponentialRampToValueAtTime(980, now + 0.18);
    g.gain.setValueAtTime(0.12, now);
    g.gain.exponentialRampToValueAtTime(0.001, now + 0.20);
    osc.connect(g);
    g.connect(c.destination);
    osc.start(now);
    osc.stop(now + 0.21);
  }

  function playNitroIgnite() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;

    const dur = 0.34;
    const bufferSize = Math.floor(c.sampleRate * dur);
    const buffer = c.createBuffer(1, bufferSize, c.sampleRate);
    const data = buffer.getChannelData(0);
    for (let i = 0; i < bufferSize; i++) {
      const env = Math.sin((i / bufferSize) * Math.PI);
      data[i] = (Math.random() * 2 - 1) * env;
    }
    const noise = c.createBufferSource();
    noise.buffer = buffer;
    const filter = c.createBiquadFilter();
    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(360, now);
    filter.frequency.exponentialRampToValueAtTime(2200, now + dur);
    filter.Q.value = 1.6;
    const ng = c.createGain();
    ng.gain.setValueAtTime(0.20, now);
    ng.gain.exponentialRampToValueAtTime(0.001, now + dur);
    noise.connect(filter);
    filter.connect(ng);
    ng.connect(c.destination);
    noise.start(now);

    const osc = c.createOscillator();
    const og = c.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(190, now);
    osc.frequency.exponentialRampToValueAtTime(780, now + 0.24);
    og.gain.setValueAtTime(0.12, now);
    og.gain.exponentialRampToValueAtTime(0.001, now + 0.26);
    osc.connect(og);
    og.connect(c.destination);
    osc.start(now);
    osc.stop(now + 0.27);
  }

  return {
    setEnabled: function (v) {
      enabled = !!v;
      if (!enabled) stopEngine();
    },
    startEngine,
    updateEngineRpm,
    playGearShift,
    stopEngine,
    playGunShot,
    playRocketLaunch,
    playExplosion,
    playImpact,
    playCrash,
    playWeaponDeploy,
    playPurchase,
    playBeep,
    playDriftBoost,
    playBoostPad,
    playNitroIgnite
  };
})();
