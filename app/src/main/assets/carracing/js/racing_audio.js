/**
 * WebAudio Procedural Motorsport Sound Engine for Apex Fury 3D
 */
window.RacingAudio = (function () {
  'use strict';

  let ctx = null;
  let enabled = true;
  let engineOsc = null;
  let engineGain = null;

  function ensureCtx() {
    if (!enabled) return null;
    if (!ctx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (AC) ctx = new AC();
    }
    if (ctx && ctx.state === 'suspended') {
      ctx.resume().catch(function () {});
    }
    return ctx;
  }

  function startEngine() {
    const c = ensureCtx();
    if (!c || engineOsc) return;
    engineOsc = c.createOscillator();
    engineGain = c.createGain();
    engineOsc.type = 'sawtooth';
    engineOsc.frequency.value = 55;
    engineGain.gain.value = 0.035;
    engineOsc.connect(engineGain);
    engineGain.connect(c.destination);
    engineOsc.start();
  }

  function updateEngineRpm(speedKmh, isNitro) {
    if (!enabled || !engineOsc || !ctx) return;
    const targetFreq = 46 + (Math.min(340, Math.max(0, speedKmh)) * 0.45) + (isNitro ? 35 : 0);
    engineOsc.frequency.setTargetAtTime(targetFreq, ctx.currentTime, 0.06);
    if (engineGain) {
      engineGain.gain.setTargetAtTime(speedKmh > 5 ? 0.045 : 0.015, ctx.currentTime, 0.08);
    }
  }

  function stopEngine() {
    try {
      if (engineOsc) {
        engineOsc.stop();
        engineOsc.disconnect();
      }
      if (engineGain) engineGain.disconnect();
    } catch (_) {}
    engineOsc = null;
    engineGain = null;
  }

  function playGunShot(isPlasma) {
    const c = ensureCtx();
    if (!c) return;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = isPlasma ? 'sine' : 'square';
    osc.frequency.setValueAtTime(isPlasma ? 980 : 420, c.currentTime);
    osc.frequency.exponentialRampToValueAtTime(isPlasma ? 240 : 95, c.currentTime + 0.08);
    g.gain.setValueAtTime(0.11, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.09);
    osc.connect(g);
    g.connect(c.destination);
    osc.start();
    osc.stop(c.currentTime + 0.09);
  }

  function playRocketLaunch() {
    const c = ensureCtx();
    if (!c) return;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'sawtooth';
    osc.frequency.setValueAtTime(160, c.currentTime);
    osc.frequency.linearRampToValueAtTime(520, c.currentTime + 0.25);
    g.gain.setValueAtTime(0.15, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.28);
    osc.connect(g);
    g.connect(c.destination);
    osc.start();
    osc.stop(c.currentTime + 0.28);
  }

  function playExplosion() {
    const c = ensureCtx();
    if (!c) return;
    const bufferSize = c.sampleRate * 0.35;
    const buffer = c.createBuffer(1, bufferSize, c.sampleRate);
    const data = buffer.getChannelData(0);
    for (let i = 0; i < bufferSize; i++) {
      data[i] = (Math.random() * 2 - 1) * Math.exp(-i / (c.sampleRate * 0.1));
    }
    const noise = c.createBufferSource();
    noise.buffer = buffer;
    const filter = c.createBiquadFilter();
    filter.type = 'lowpass';
    filter.frequency.value = 320;
    const g = c.createGain();
    g.gain.setValueAtTime(0.28, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.35);
    noise.connect(filter);
    filter.connect(g);
    g.connect(c.destination);
    noise.start();
  }

  function playImpact() {
    const c = ensureCtx();
    if (!c) return;
    const osc = c.createOscillator();
    const g = c.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(140, c.currentTime);
    osc.frequency.exponentialRampToValueAtTime(42, c.currentTime + 0.14);
    g.gain.setValueAtTime(0.18, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.15);
    osc.connect(g);
    g.connect(c.destination);
    osc.start();
    osc.stop(c.currentTime + 0.15);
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

  function playNitroIgnite() {
    const c = ensureCtx();
    if (!c) return;
    const now = c.currentTime;

    // 1. Filtered plasma whoosh burst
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
    ng.gain.setValueAtTime(0.18, now);
    ng.gain.exponentialRampToValueAtTime(0.001, now + dur);
    noise.connect(filter);
    filter.connect(ng);
    ng.connect(c.destination);
    noise.start(now);

    // 2. Turbine rising harmonic sweep
    const osc = c.createOscillator();
    const og = c.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(190, now);
    osc.frequency.exponentialRampToValueAtTime(780, now + 0.24);
    og.gain.setValueAtTime(0.11, now);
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
    stopEngine,
    playGunShot,
    playRocketLaunch,
    playExplosion,
    playImpact,
    playBeep,
    playDriftBoost,
    playNitroIgnite
  };
})();
