/*
 * FinPlay Badminton Pro — audio engine.
 *
 * All sounds are synthesised at runtime with the Web Audio API (original, no third-party
 * recordings), so the game ships with zero licensing risk. Every effect has several
 * randomised variations, voices are pooled/rate-limited, and there are independent
 * buses for Master / SFX / Crowd / UI / Voice.
 *
 * Optional: drop licensed recordings into assets/badminton/audio/<name>.ogg
 * (names listed in SAMPLE_SLOTS). If a file exists it replaces the synthesised voice.
 */
(function (root) {
  'use strict';
  var SAMPLE_SLOTS = ['hit_light', 'hit_normal', 'hit_smash', 'hit_net_shot', 'whoosh', 'net_touch', 'land', 'squeak', 'step',
    'crowd_loop', 'applause', 'cheer', 'whistle', 'ui_click', 'ui_confirm', 'reward'];

  function BMAudio() {
    this.ctx = null;
    this.vol = { master: 0.9, sfx: 1, crowd: 0.55, ui: 0.7, voice: 1 };
    this.enabled = true;
    this.samples = {};
    this.lastPlay = {};
    this.active = 0;
    this.maxVoices = 24;
    this.crowdNode = null;
    this.excite = 0;
    this.speech = (typeof window !== 'undefined' && window.speechSynthesis) ? window.speechSynthesis : null;
    this.language = 'en';
  }

  BMAudio.prototype.init = function () {
    if (this.ctx) return;
    var AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return;
    this.ctx = new AC();
    var c = this.ctx;
    this.master = c.createGain();
    this.comp = c.createDynamicsCompressor();
    this.comp.threshold.value = -16; this.comp.ratio.value = 4; this.comp.attack.value = 0.004; this.comp.release.value = 0.2;
    this.master.connect(this.comp); this.comp.connect(c.destination);
    this.bus = {};
    var self = this;
    ['sfx', 'crowd', 'ui', 'voice'].forEach(function (k) { var g = c.createGain(); g.connect(self.master); self.bus[k] = g; });
    // hall reverb (generated impulse) for SFX and crowd
    this.reverb = c.createConvolver();
    this.reverb.buffer = this.makeImpulse(2.1, 2.6);
    this.revGain = c.createGain(); this.revGain.gain.value = 0.22;
    this.reverb.connect(this.revGain); this.revGain.connect(this.master);
    this.noiseBuf = this.makeNoise(2);
    this.applyVolumes();
    this.loadOptionalSamples();
  };

  BMAudio.prototype.resume = function () { this.init(); if (this.ctx && this.ctx.state === 'suspended') this.ctx.resume(); };

  BMAudio.prototype.applyVolumes = function () {
    if (!this.ctx) return;
    this.master.gain.value = this.enabled ? this.vol.master : 0;
    this.bus.sfx.gain.value = this.vol.sfx;
    this.bus.crowd.gain.value = this.vol.crowd;
    this.bus.ui.gain.value = this.vol.ui;
    this.bus.voice.gain.value = this.vol.voice;
  };
  BMAudio.prototype.setVolumes = function (v) { for (var k in v) this.vol[k] = v[k]; this.applyVolumes(); };
  BMAudio.prototype.setEnabled = function (on) { this.enabled = !!on; this.applyVolumes(); };

  BMAudio.prototype.makeNoise = function (sec) {
    var c = this.ctx, n = Math.floor(c.sampleRate * sec), b = c.createBuffer(1, n, c.sampleRate), d = b.getChannelData(0);
    for (var i = 0; i < n; i++) d[i] = Math.random() * 2 - 1;
    return b;
  };
  BMAudio.prototype.makeImpulse = function (sec, decay) {
    var c = this.ctx, n = Math.floor(c.sampleRate * sec), b = c.createBuffer(2, n, c.sampleRate);
    for (var ch = 0; ch < 2; ch++) {
      var d = b.getChannelData(ch);
      for (var i = 0; i < n; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / n, decay) * (i < 400 ? i / 400 : 1);
    }
    return b;
  };

  BMAudio.prototype.loadOptionalSamples = function () {
    var self = this;
    if (typeof fetch !== 'function') return;
    // Only files listed in audio/manifest.json are requested (no blind network probes).
    fetch('audio/manifest.json').then(function (r) { if (!r.ok) throw 0; return r.json(); }).then(function (man) {
      (man.files || []).filter(function (n) { return SAMPLE_SLOTS.indexOf(n) >= 0; }).forEach(function (name) { self.loadSample(name); });
    }).catch(function () { /* no optional recordings bundled — synthesis only */ });
  };
  BMAudio.prototype.loadSample = function (name) {
    var self = this;
    {
      fetch('audio/' + name + '.ogg').then(function (r) { if (!r.ok) throw 0; return r.arrayBuffer(); })
        .then(function (ab) { return self.ctx.decodeAudioData(ab); })
        .then(function (buf) { self.samples[name] = buf; })
        .catch(function () { /* synthesised fallback */ });
    }
  };

  BMAudio.prototype.canPlay = function (key, minGap) {
    if (!this.ctx || !this.enabled) return false;
    var t = this.ctx.currentTime;
    if (this.lastPlay[key] && t - this.lastPlay[key] < (minGap || 0.03)) return false;
    if (this.active >= this.maxVoices) return false;
    this.lastPlay[key] = t;
    return true;
  };

  BMAudio.prototype.track = function (node, dur) {
    var self = this; this.active++;
    setTimeout(function () { self.active = Math.max(0, self.active - 1); try { node.disconnect(); } catch (e) { } }, (dur + 0.1) * 1000);
  };

  BMAudio.prototype.panner = function (pan) {
    var c = this.ctx;
    if (c.createStereoPanner) { var p = c.createStereoPanner(); p.pan.value = Math.max(-1, Math.min(1, pan || 0)); return p; }
    return c.createGain();
  };

  BMAudio.prototype.playSample = function (name, bus, gain, rate, pan) {
    var buf = this.samples[name]; if (!buf) return false;
    var c = this.ctx, s = c.createBufferSource(), g = c.createGain(), p = this.panner(pan);
    s.buffer = buf; s.playbackRate.value = rate || 1; g.gain.value = gain;
    s.connect(g); g.connect(p); p.connect(this.bus[bus]);
    if (bus !== 'ui') p.connect(this.reverb);
    s.start(); this.track(g, buf.duration / (rate || 1));
    return true;
  };

  /** Noise burst through a band-pass — the core of racket/string impacts. */
  BMAudio.prototype.burst = function (o) {
    var c = this.ctx, t = c.currentTime + (o.delay || 0);
    var src = c.createBufferSource(); src.buffer = this.noiseBuf;
    var bp = c.createBiquadFilter(); bp.type = o.type || 'bandpass'; bp.frequency.value = o.freq; bp.Q.value = o.q || 1.2;
    var g = c.createGain(); g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(o.gain, t + (o.attack || 0.002));
    g.gain.exponentialRampToValueAtTime(0.0001, t + o.dur);
    var p = this.panner(o.pan);
    src.connect(bp); bp.connect(g); g.connect(p); p.connect(this.bus[o.bus || 'sfx']);
    if (o.wet) { var w = c.createGain(); w.gain.value = o.wet; p.connect(w); w.connect(this.reverb); }
    src.start(t, Math.random() * 1.5, o.dur + 0.05); this.track(g, o.dur + (o.delay || 0));
  };

  BMAudio.prototype.tone = function (o) {
    var c = this.ctx, t = c.currentTime + (o.delay || 0);
    var osc = c.createOscillator(); osc.type = o.wave || 'sine';
    osc.frequency.setValueAtTime(o.f0, t);
    if (o.f1) osc.frequency.exponentialRampToValueAtTime(o.f1, t + o.dur);
    var g = c.createGain(); g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(o.gain, t + (o.attack || 0.004));
    g.gain.exponentialRampToValueAtTime(0.0001, t + o.dur);
    var p = this.panner(o.pan);
    osc.connect(g); g.connect(p); p.connect(this.bus[o.bus || 'sfx']);
    if (o.wet) { var w = c.createGain(); w.gain.value = o.wet; p.connect(w); w.connect(this.reverb); }
    osc.start(t); osc.stop(t + o.dur + 0.02); this.track(g, o.dur + (o.delay || 0));
  };

  function rnd(a, b) { return a + Math.random() * (b - a); }

  // ------------------------------------------------------------- effects
  /** power 0..1, shot family decides timbre; pan -1..1 */
  BMAudio.prototype.hit = function (shot, power, pan) {
    if (!this.canPlay('hit', 0.04)) return;
    var smash = /SMASH|KILL/.test(shot), soft = /NET_SHOT|DROP|BLOCK|SERVE_LOW|SERVE_BACKHAND/.test(shot);
    var name = smash ? 'hit_smash' : (soft ? (shot === 'NET_SHOT' ? 'hit_net_shot' : 'hit_light') : 'hit_normal');
    var gain = soft ? 0.35 : (smash ? 1.0 : 0.7);
    if (this.playSample(name, 'sfx', gain * (0.75 + power * 0.25), rnd(0.94, 1.06), pan)) return;
    // synthesised: string "ping" + cork "tock" + frame body
    var f = smash ? rnd(2600, 3200) : (soft ? rnd(1500, 1900) : rnd(2100, 2500));
    this.burst({ freq: f, q: smash ? 2.4 : 3.2, gain: gain * 0.9, dur: smash ? 0.11 : 0.07, pan: pan, wet: 0.25 });
    this.burst({ freq: rnd(5200, 6800), q: 1, type: 'highpass', gain: gain * (smash ? 0.55 : 0.25), dur: 0.035, pan: pan });
    this.tone({ f0: smash ? rnd(820, 900) : rnd(560, 680), f1: smash ? 300 : 260, gain: gain * 0.35, dur: smash ? 0.09 : 0.06, wave: 'triangle', pan: pan, wet: 0.2 });
    if (smash) this.burst({ freq: 180, q: 0.7, type: 'lowpass', gain: 0.5, dur: 0.12, pan: pan });
  };

  BMAudio.prototype.whoosh = function (power, pan) {
    if (!this.canPlay('whoosh', 0.08)) return;
    if (this.playSample('whoosh', 'sfx', 0.3 + power * 0.4, rnd(0.9, 1.15), pan)) return;
    var c = this.ctx, t = c.currentTime;
    var src = c.createBufferSource(); src.buffer = this.noiseBuf;
    var bp = c.createBiquadFilter(); bp.type = 'bandpass'; bp.Q.value = 2.5;
    bp.frequency.setValueAtTime(500, t); bp.frequency.exponentialRampToValueAtTime(2600 + power * 1800, t + 0.12); bp.frequency.exponentialRampToValueAtTime(700, t + 0.24);
    var g = c.createGain(); g.gain.setValueAtTime(0.0001, t); g.gain.exponentialRampToValueAtTime(0.12 + power * 0.25, t + 0.09); g.gain.exponentialRampToValueAtTime(0.0001, t + 0.26);
    var p = this.panner(pan);
    src.connect(bp); bp.connect(g); g.connect(p); p.connect(this.bus.sfx);
    src.start(t, Math.random(), 0.3); this.track(g, 0.3);
  };

  BMAudio.prototype.squeak = function (pan) {
    if (!this.canPlay('squeak', 0.22) || Math.random() < 0.35) return;
    if (this.playSample('squeak', 'sfx', 0.35, rnd(0.9, 1.2), pan)) return;
    var f = rnd(1800, 2600);
    this.tone({ f0: f, f1: f * rnd(1.15, 1.45), gain: 0.07, dur: rnd(0.06, 0.13), wave: 'sawtooth', pan: pan, wet: 0.3 });
    this.tone({ f0: f * 1.5, f1: f * 1.9, gain: 0.03, dur: 0.08, wave: 'square', pan: pan });
  };

  BMAudio.prototype.step = function (pan, hard) {
    if (!this.canPlay('step', 0.09)) return;
    if (this.playSample('step', 'sfx', hard ? 0.4 : 0.22, rnd(0.85, 1.15), pan)) return;
    this.burst({ freq: rnd(140, 220), q: 0.8, type: 'lowpass', gain: hard ? 0.35 : 0.16, dur: 0.07, pan: pan, wet: 0.15 });
    if (hard) this.tone({ f0: 90, f1: 50, gain: 0.25, dur: 0.1, pan: pan });
  };

  BMAudio.prototype.land = function (pan, onLine) {
    if (!this.canPlay('land', 0.1)) return;
    if (this.playSample('land', 'sfx', 0.45, rnd(0.9, 1.1), pan)) return;
    this.burst({ freq: rnd(900, 1300), q: 2, gain: 0.25, dur: 0.05, pan: pan, wet: 0.35 });
    this.tone({ f0: 300, f1: 160, gain: 0.12, dur: 0.06, pan: pan });
  };

  BMAudio.prototype.netTouch = function (pan) {
    if (!this.canPlay('net', 0.1)) return;
    if (this.playSample('net_touch', 'sfx', 0.5, 1, pan)) return;
    this.burst({ freq: 420, q: 0.9, gain: 0.3, dur: 0.18, pan: pan, wet: 0.2 });
    this.burst({ freq: 2400, q: 4, gain: 0.08, dur: 0.12, pan: pan, delay: 0.02 });
  };

  BMAudio.prototype.whistle = function () {
    if (!this.canPlay('whistle', 0.3)) return;
    if (this.playSample('whistle', 'sfx', 0.5, 1, 0)) return;
    this.tone({ f0: 2950, gain: 0.12, dur: 0.32, wave: 'sine', wet: 0.4 });
    this.tone({ f0: 3020, gain: 0.08, dur: 0.32, wave: 'sine' });
  };

  BMAudio.prototype.ui = function (kind) {
    if (!this.canPlay('ui' + kind, 0.04)) return;
    var map = { click: 'ui_click', confirm: 'ui_confirm', reward: 'reward' };
    if (map[kind] && this.playSample(map[kind], 'ui', 0.6, 1, 0)) return;
    if (kind === 'click') this.tone({ f0: 1250, f1: 900, gain: 0.12, dur: 0.05, wave: 'triangle', bus: 'ui' });
    else if (kind === 'confirm') { this.tone({ f0: 660, gain: 0.12, dur: 0.09, bus: 'ui' }); this.tone({ f0: 990, gain: 0.12, dur: 0.14, delay: 0.07, bus: 'ui' }); }
    else if (kind === 'ready') { this.tone({ f0: 520, gain: 0.1, dur: 0.1, bus: 'ui' }); this.tone({ f0: 780, gain: 0.1, dur: 0.16, delay: 0.09, bus: 'ui' }); }
    else if (kind === 'reward') { [523, 659, 784, 1047].forEach(function (f, i) { this.tone({ f0: f, gain: 0.1, dur: 0.22, delay: i * 0.09, bus: 'ui', wave: 'triangle' }); }, this); }
    else if (kind === 'error') this.tone({ f0: 220, f1: 160, gain: 0.12, dur: 0.18, wave: 'square', bus: 'ui' });
    else if (kind === 'count') this.tone({ f0: 880, gain: 0.14, dur: 0.12, bus: 'ui' });
    else if (kind === 'go') this.tone({ f0: 1320, gain: 0.16, dur: 0.3, bus: 'ui' });
  };

  // ------------------------------------------------------------- crowd
  BMAudio.prototype.startCrowd = function (size) {
    if (!this.ctx) return;
    this.stopCrowd();
    var c = this.ctx;
    var src = c.createBufferSource(); src.buffer = this.makeNoise(4); src.loop = true;
    var lp = c.createBiquadFilter(); lp.type = 'bandpass'; lp.frequency.value = 520; lp.Q.value = 0.6;
    var g = c.createGain(); g.gain.value = 0.05 * (size || 1);
    // slow modulation = murmuring
    var lfo = c.createOscillator(); lfo.frequency.value = 0.23; var lg = c.createGain(); lg.gain.value = 0.015 * (size || 1);
    lfo.connect(lg); lg.connect(g.gain); lfo.start();
    src.connect(lp); lp.connect(g); g.connect(this.bus.crowd); g.connect(this.reverb);
    src.start();
    this.crowdNode = { src: src, g: g, lfo: lfo, base: 0.05 * (size || 1) };
    if (this.samples.crowd_loop) {
      var s = c.createBufferSource(); s.buffer = this.samples.crowd_loop; s.loop = true;
      var sg = c.createGain(); sg.gain.value = 0.5; s.connect(sg); sg.connect(this.bus.crowd); s.start();
      g.gain.value = 0.0; this.crowdNode.sample = s;
    }
  };
  BMAudio.prototype.stopCrowd = function () {
    if (!this.crowdNode) return;
    try { this.crowdNode.src.stop(); this.crowdNode.lfo.stop(); this.crowdNode.sample && this.crowdNode.sample.stop(); } catch (e) { }
    this.crowdNode = null;
  };
  /** Rally tension raises the crowd bed slightly; keep gameplay audible. */
  BMAudio.prototype.setTension = function (t) {
    if (!this.crowdNode || !this.ctx) return;
    this.crowdNode.g.gain.setTargetAtTime(this.crowdNode.base * (1 + Math.min(1, t) * 0.8), this.ctx.currentTime, 0.4);
  };

  BMAudio.prototype.applause = function (intensity) {
    if (!this.ctx || !this.canPlay('applause', 0.8)) return;
    intensity = intensity == null ? 1 : intensity;
    if (this.playSample('applause', 'crowd', 0.6 * intensity, 1, 0)) return;
    var claps = Math.round(60 + intensity * 120);
    for (var i = 0; i < claps; i++) {
      var d = Math.random() * (1.4 + intensity) * (Math.random() < 0.7 ? 0.6 : 1);
      this.burst({ freq: rnd(900, 2600), q: rnd(1.5, 3), gain: rnd(0.02, 0.06) * intensity, dur: rnd(0.02, 0.05), delay: d, pan: rnd(-0.9, 0.9), bus: 'crowd', wet: 0.4 });
    }
  };

  BMAudio.prototype.cheer = function (intensity) {
    if (!this.ctx || !this.canPlay('cheer', 1.0)) return;
    intensity = intensity == null ? 1 : intensity;
    if (this.playSample('cheer', 'crowd', 0.6 * intensity, 1, 0)) return;
    var c = this.ctx, t = c.currentTime;
    for (var v = 0; v < 6; v++) {
      var src = c.createBufferSource(); src.buffer = this.noiseBuf;
      var bp = c.createBiquadFilter(); bp.type = 'bandpass'; bp.Q.value = 3;
      var f0 = rnd(420, 900);
      bp.frequency.setValueAtTime(f0, t); bp.frequency.linearRampToValueAtTime(f0 * rnd(1.2, 1.6), t + 0.5); bp.frequency.linearRampToValueAtTime(f0, t + 1.6);
      var g = c.createGain(); g.gain.setValueAtTime(0.0001, t); g.gain.exponentialRampToValueAtTime(0.06 * intensity, t + 0.25); g.gain.exponentialRampToValueAtTime(0.0001, t + 1.8);
      var p = this.panner(rnd(-0.8, 0.8));
      src.connect(bp); bp.connect(g); g.connect(p); p.connect(this.bus.crowd); p.connect(this.reverb);
      src.start(t, Math.random(), 1.9); this.track(g, 1.9);
    }
    this.applause(intensity * 0.8);
  };

  BMAudio.prototype.oooh = function () {
    if (!this.ctx || !this.canPlay('oooh', 1.2)) return;
    var c = this.ctx, t = c.currentTime;
    for (var v = 0; v < 5; v++) {
      var o = c.createOscillator(); o.type = 'sawtooth';
      var f = rnd(140, 260); o.frequency.setValueAtTime(f, t); o.frequency.linearRampToValueAtTime(f * 0.82, t + 1.1);
      var lp = c.createBiquadFilter(); lp.type = 'lowpass'; lp.frequency.value = 700;
      var g = c.createGain(); g.gain.setValueAtTime(0.0001, t); g.gain.exponentialRampToValueAtTime(0.025, t + 0.3); g.gain.exponentialRampToValueAtTime(0.0001, t + 1.3);
      o.connect(lp); lp.connect(g); g.connect(this.bus.crowd); g.connect(this.reverb);
      o.start(t); o.stop(t + 1.35); this.track(g, 1.35);
    }
  };

  // ------------------------------------------------------------- umpire
  /** Umpire calls via the platform TTS when available; a chime otherwise. */
  BMAudio.prototype.announce = function (text) {
    if (!this.enabled || this.vol.voice <= 0.01) return;
    if (this.speech && typeof SpeechSynthesisUtterance !== 'undefined') {
      try {
        this.speech.cancel();
        var u = new SpeechSynthesisUtterance(text);
        u.rate = 1.0; u.pitch = 0.95; u.volume = Math.min(1, this.vol.voice * this.vol.master);
        u.lang = 'en-GB';
        this.speech.speak(u);
        return;
      } catch (e) { }
    }
    if (this.ctx) { this.tone({ f0: 740, gain: 0.08, dur: 0.12, bus: 'voice' }); this.tone({ f0: 990, gain: 0.08, dur: 0.18, delay: 0.1, bus: 'voice' }); }
  };

  root.BMAudio = BMAudio;
  root.BMAudio.SAMPLE_SLOTS = SAMPLE_SLOTS;
})(typeof self !== 'undefined' ? self : this);
