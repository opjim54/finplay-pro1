/**
 * FynPlay Strike Arena — Multi-Channel Audio Engine
 * Loads packaged WAV sound effects from `assets/strikearena/audio/` with WebAudio buffer cache,
 * distance-based spatial attenuation, and independent volume sliders for:
 * Master, Music, SFX, Weapon Sounds, Voice Chat, and Ambient Sounds.
 */
window.StrikeAudio = (function () {
  'use strict';

  const STORAGE_KEY = 'fynplay_strike_audio_v1';

  const DEFAULT_VOLUMES = {
    master: 0.90,
    music: 0.45,
    sfx: 0.85,
    weapon: 0.90,
    voice: 0.95,
    ambient: 0.55,
    muted: false
  };

  let volumes = loadVolumes();
  let audioCtx = null;
  const buffers = {};
  const htmlAudioPool = {};
  let musicOscJob = null;

  // name -> number of recorded variations (name.wav, name__2.wav, name__3.wav ...)
  const SOUND_VARIANTS = {
    pistol_fire: 3, smg_fire: 3, rifle_fire: 3, shotgun_fire: 3, sniper_fire: 3, lmg_fire: 3,
    rocket_fire: 2, energy_fire: 2, flamethrower_loop: 1, melee_slash: 2,
    reload_clip: 1, weapon_switch: 1, empty_click: 1,
    bullet_impact: 3, bullet_whiz: 2,
    grenade_throw: 1, grenade_bounce: 3, explosion_blast: 3,
    jetpack_thrust: 1, jetpack_ignite: 1, jetpack_stop: 1,
    footstep: 4, jump: 1, land_thud: 1, player_hurt: 1,
    pickup_item: 1, kill_confirm: 1, hit_marker: 1, victory_fanfare: 1, defeat_cue: 1,
    ui_click: 1, countdown_beep: 1, match_start: 1,
    ambient_wind: 1, ambient_jungle: 1, ambient_industrial: 1, ambient_cave: 1, ambient_snow: 1, ambient_scifi: 1
  };
  const SOUND_FILES = Object.keys(SOUND_VARIANTS);
  // Mix priorities & polyphony caps keep rapid fire from drowning everything else
  const MAX_VOICES_PER_SOUND = { footstep: 3, bullet_impact: 4, bullet_whiz: 2, smg_fire: 5, lmg_fire: 5, rifle_fire: 5, flamethrower_loop: 2, hit_marker: 2 };
  const MAX_TOTAL_VOICES = 28;
  const SOUND_GAIN = { footstep: 0.45, bullet_impact: 0.55, bullet_whiz: 0.6, hit_marker: 0.7, ui_click: 0.6, land_thud: 0.8, empty_click: 0.7 };
  const activeVoices = {};
  let totalVoices = 0;
  let busIn = null, compressor = null;
  const loops = {};
  let ambientNode = null, ambientName = null;
  let listenerX = null, viewWidth = 900;

  function loadVolumes() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (raw) {
        return Object.assign({}, DEFAULT_VOLUMES, JSON.parse(raw));
      }
    } catch (_) {}
    return Object.assign({}, DEFAULT_VOLUMES);
  }

  function saveVolumes() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(volumes));
    } catch (_) {}
  }

  function getOut() {
    if (!audioCtx) return null;
    if (!busIn) {
      // master bus: gentle compression/limiting so explosions + gunfire stay punchy without clipping
      compressor = audioCtx.createDynamicsCompressor();
      compressor.threshold.value = -14;
      compressor.knee.value = 10;
      compressor.ratio.value = 4;
      compressor.attack.value = 0.004;
      compressor.release.value = 0.18;
      busIn = audioCtx.createGain();
      busIn.gain.value = 1.0;
      busIn.connect(compressor);
      compressor.connect(audioCtx.destination);
    }
    return busIn;
  }

  function init() {
    if (!audioCtx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (AC) {
        audioCtx = new AC();
        document.addEventListener('visibilitychange', function () {
          if (!audioCtx) return;
          if (document.hidden) audioCtx.suspend().catch(function () {});
          else audioCtx.resume().catch(function () {});
        });
      }
    }
    if (audioCtx && audioCtx.state === 'suspended' && !document.hidden) {
      audioCtx.resume().catch(function () {});
    }
    SOUND_FILES.forEach(function (name) {
      const count = SOUND_VARIANTS[name] || 1;
      for (let v = 1; v <= count; v++) {
        const key = v === 1 ? name : name + '__' + v;
        if (buffers[key] || htmlAudioPool[key] || buffers[key] === null) continue;
        buffers[key] = null; // loading marker
        const url = 'audio/' + key + '.wav';
        if (audioCtx) {
          fetch(url)
            .then(function (r) { if (!r.ok) throw new Error('missing'); return r.arrayBuffer(); })
            .then(function (ab) { return new Promise(function (res, rej) { audioCtx.decodeAudioData(ab, res, rej); }); })
            .then(function (buf) { buffers[key] = buf; })
            .catch(function () { delete buffers[key]; htmlAudioPool[key] = new Audio(url); });
        } else {
          htmlAudioPool[key] = new Audio(url);
        }
      }
    });
  }

  function pickVariant(name) {
    const count = SOUND_VARIANTS[name] || 1;
    let v = 1;
    if (count > 1) {
      // avoid repeating the same variation twice in a row
      const last = pickVariant._last[name] || 0;
      v = 1 + Math.floor(Math.random() * count);
      if (v === last) v = (v % count) + 1;
      pickVariant._last[name] = v;
    }
    const key = v === 1 ? name : name + '__' + v;
    return buffers[key] ? key : name;
  }
  pickVariant._last = {};

  function setListener(worldX, screenWidthWorld) {
    listenerX = typeof worldX === 'number' ? worldX : null;
    if (screenWidthWorld) viewWidth = screenWidthWorld;
  }

  function setVolume(channel, value) {
    if (channel in volumes) {
      volumes[channel] = Math.max(0, Math.min(1, Number(value) || 0));
      saveVolumes();
    }
  }

  function getVolumes() {
    return Object.assign({}, volumes);
  }

  function toggleMute() {
    volumes.muted = !volumes.muted;
    saveVolumes();
    if (volumes.muted) stopAllLoops();
    return volumes.muted;
  }

  /**
   * Synthesizes an expressive Mini Militia-style commando death scream ("AAARGHH!" / "UAAAGH!")
   * using glottal harmonics, 3 parallel vocal formant bandpass filters, throat rasp noise,
   * and dramatic pitch falloff so every enemy elimination feels punchy and iconic.
   */
  function playDeathScream(distancePx, isExplosionDeath) {
    if (volumes.muted) return;
    if (!audioCtx) init();
    if (!audioCtx) return;
    if (audioCtx.state === 'suspended') {
      audioCtx.resume().catch(function () {});
    }

    let distGain = 1.0;
    if (typeof distancePx === 'number' && distancePx > 120) {
      distGain = Math.max(0.28, 1.0 - (distancePx - 120) / 1800);
    }
    const finalGain = Math.max(0, Math.min(1, volumes.master * volumes.sfx * distGain));
    if (finalGain <= 0.01) return;

    try {
      const now = audioCtx.currentTime;
      const variant = Math.floor(Math.random() * 3);
      const dur = isExplosionDeath ? (0.68 + Math.random() * 0.14) : (0.50 + Math.random() * 0.14);

      // Base vocal pitch per voice variant (comic commando shout range)
      const startFreq = (variant === 0 ? 415 : variant === 1 ? 355 : 465) * (isExplosionDeath ? 1.12 : 1.0);
      const peakFreq = startFreq * 1.16;
      const endFreq = startFreq * (isExplosionDeath ? 0.36 : 0.44);

      // 1. Glottal pulse oscillator (sawtooth rich in vocal harmonics) + subtle throat vibrato
      const voiceOsc = audioCtx.createOscillator();
      voiceOsc.type = 'sawtooth';
      voiceOsc.frequency.setValueAtTime(startFreq, now);
      voiceOsc.frequency.exponentialRampToValueAtTime(peakFreq, now + 0.065);
      voiceOsc.frequency.exponentialRampToValueAtTime(endFreq, now + dur);

      // Vocal cord rasp / vibrato LFO
      const lfo = audioCtx.createOscillator();
      const lfoGain = audioCtx.createGain();
      lfo.type = 'sine';
      lfo.frequency.setValueAtTime(21 + Math.random() * 7, now);
      lfoGain.gain.setValueAtTime(16, now);
      lfoGain.gain.exponentialRampToValueAtTime(5, now + dur);
      lfo.connect(lfoGain);
      lfoGain.connect(voiceOsc.frequency);

      // Sub-harmonic chest tone for fuller male commando yell
      const chestOsc = audioCtx.createOscillator();
      chestOsc.type = 'triangle';
      chestOsc.frequency.setValueAtTime(startFreq * 0.5, now);
      chestOsc.frequency.exponentialRampToValueAtTime(peakFreq * 0.5, now + 0.065);
      chestOsc.frequency.exponentialRampToValueAtTime(endFreq * 0.5, now + dur);
      const chestGain = audioCtx.createGain();
      chestGain.gain.value = 0.42;
      chestOsc.connect(chestGain);

      // 2. Breathy shout aspiration noise (throat grit)
      const noiseLen = Math.max(1, Math.floor(audioCtx.sampleRate * dur));
      const noiseBuf = audioCtx.createBuffer(1, noiseLen, audioCtx.sampleRate);
      const noiseData = noiseBuf.getChannelData(0);
      for (let i = 0; i < noiseLen; i++) {
        noiseData[i] = (Math.random() * 2 - 1);
      }
      const noiseSrc = audioCtx.createBufferSource();
      noiseSrc.buffer = noiseBuf;
      const noiseGain = audioCtx.createGain();
      noiseGain.gain.value = 0.24;
      noiseSrc.connect(noiseGain);

      // 3. Three parallel vocal formant filters ("AAAH!" -> "OOH!" vowel contour)
      const formantMix = audioCtx.createGain();
      formantMix.gain.setValueAtTime(0.001, now);
      formantMix.gain.linearRampToValueAtTime(finalGain * 0.92, now + 0.028);
      formantMix.gain.setValueAtTime(finalGain * 0.85, now + dur * 0.42);
      formantMix.gain.exponentialRampToValueAtTime(0.001, now + dur);

      const formants = [
        { f0: 820, f1: 520, q: 4.2, g: 1.05 },   // F1 open "AAH"
        { f0: 1420, f1: 960, q: 5.0, g: 0.78 },  // F2 shout cavity
        { f0: 2650, f1: 2150, q: 5.8, g: 0.36 }  // F3 presence/scream bite
      ];

      formants.forEach(function (fm) {
        const bp = audioCtx.createBiquadFilter();
        bp.type = 'bandpass';
        bp.frequency.setValueAtTime(fm.f0, now);
        bp.frequency.exponentialRampToValueAtTime(fm.f1, now + dur);
        bp.Q.value = fm.q;

        const fg = audioCtx.createGain();
        fg.gain.value = fm.g;

        voiceOsc.connect(bp);
        chestGain.connect(bp);
        noiseGain.connect(bp);
        bp.connect(fg);
        fg.connect(formantMix);
      });

      formantMix.connect(getOut());

      voiceOsc.start(now);
      chestOsc.start(now);
      lfo.start(now);
      noiseSrc.start(now);

      const stopAt = now + dur + 0.02;
      voiceOsc.stop(stopAt);
      chestOsc.stop(stopAt);
      lfo.stop(stopAt);
      noiseSrc.stop(stopAt);
    } catch (_) {}
  }

  /**
   * Plays a sound effect with optional 2D spatial distance attenuation.
   * @param {string} name Sound key
   * @param {string} category 'weapon' | 'sfx' | 'ambient'
   * @param {number} distancePx Optional distance from listener (camera center)
   */
  function categoryVolume(category) {
    return category === 'weapon' ? volumes.weapon
      : category === 'ambient' ? volumes.ambient
        : category === 'music' ? volumes.music
          : volumes.sfx;
  }

  function play(name, category, distancePx, worldX) {
    if (name === 'enemy_death_scream') {
      playDeathScream(distancePx, category === 'explosion');
      return;
    }
    if (volumes.muted) return;
    if (!audioCtx) init();
    if (audioCtx && audioCtx.state === 'suspended' && !document.hidden) {
      audioCtx.resume().catch(function () {});
    }

    let distGain = 1.0;
    if (typeof distancePx === 'number' && distancePx > 100) {
      // smooth inverse-distance roll-off (nearby fights loud, far fights audible but distant)
      distGain = Math.max(0.08, 1 / (1 + (distancePx - 100) / 420));
    }
    const finalGain = Math.max(0, Math.min(1.2, volumes.master * categoryVolume(category) * distGain * (SOUND_GAIN[name] || 1)));
    if (finalGain <= 0.01) return;

    const key = pickVariant(name);
    if (audioCtx && buffers[key]) {
      const cap = MAX_VOICES_PER_SOUND[name] || 6;
      if ((activeVoices[name] || 0) >= cap) return;
      if (totalVoices >= MAX_TOTAL_VOICES && distGain < 0.6) return; // drop distant sounds first
      try {
        const src = audioCtx.createBufferSource();
        src.buffer = buffers[key];
        if (category === 'weapon' || name === 'footstep' || name === 'bullet_impact' || name === 'grenade_bounce') {
          src.playbackRate.value = 0.95 + Math.random() * 0.1;
        }
        const gainNode = audioCtx.createGain();
        gainNode.gain.value = finalGain;
        let tail = gainNode;
        // stereo placement from world position relative to the listener (2D panning)
        if (typeof worldX === 'number' && listenerX !== null && audioCtx.createStereoPanner) {
          const pan = audioCtx.createStereoPanner();
          pan.pan.value = Math.max(-0.85, Math.min(0.85, (worldX - listenerX) / (viewWidth * 0.6)));
          gainNode.connect(pan);
          tail = pan;
        }
        // distant sounds lose their highs
        if (distGain < 0.55) {
          const lpf = audioCtx.createBiquadFilter();
          lpf.type = 'lowpass';
          lpf.frequency.value = 1200 + 9000 * distGain;
          tail.connect(lpf);
          tail = lpf;
        }
        src.connect(gainNode);
        tail.connect(getOut());
        activeVoices[name] = (activeVoices[name] || 0) + 1;
        totalVoices++;
        src.onended = function () {
          activeVoices[name] = Math.max(0, (activeVoices[name] || 1) - 1);
          totalVoices = Math.max(0, totalVoices - 1);
        };
        src.start(0);
        return;
      } catch (_) {}
    }

    const fallback = htmlAudioPool[key] || htmlAudioPool[name];
    if (fallback) {
      try {
        const clone = fallback.cloneNode();
        clone.volume = Math.min(1, finalGain);
        clone.play().catch(function () {});
      } catch (_) {}
    }
  }

  // Seamless looping sounds (jetpack thrust, flamethrower) with click-free fades and ignition/shutdown cues
  function setLoop(name, on, category) {
    const cur = loops[name];
    if (on) {
      if (cur || volumes.muted) return;
      if (!audioCtx) init();
      if (!audioCtx || !buffers[name]) return;
      try {
        const src = audioCtx.createBufferSource();
        src.buffer = buffers[name];
        src.loop = true;
        const g = audioCtx.createGain();
        const target = volumes.master * categoryVolume(category || 'sfx') * 0.55;
        g.gain.setValueAtTime(0.0001, audioCtx.currentTime);
        g.gain.linearRampToValueAtTime(target, audioCtx.currentTime + 0.09);
        src.connect(g);
        g.connect(getOut());
        src.start(0, Math.random() * Math.max(0, buffers[name].duration - 0.1));
        loops[name] = { src: src, gain: g };
        if (name === 'jetpack_thrust') play('jetpack_ignite', 'sfx');
      } catch (_) {}
    } else if (cur) {
      delete loops[name];
      try {
        const t = audioCtx.currentTime;
        cur.gain.gain.cancelScheduledValues(t);
        cur.gain.gain.setValueAtTime(cur.gain.gain.value, t);
        cur.gain.gain.linearRampToValueAtTime(0.0001, t + 0.12);
        cur.src.stop(t + 0.14);
      } catch (_) {}
      if (name === 'jetpack_thrust') play('jetpack_stop', 'sfx');
    }
  }

  function stopAllLoops() {
    Object.keys(loops).forEach(function (n) { setLoop(n, false); });
    stopAmbient();
  }

  // Per-map ambience bed (wind / jungle / industrial / cave / snow / sci-fi)
  function startAmbient(mapAmbientType) {
    const t = String(mapAmbientType || '').toLowerCase();
    const name = /jungle|forest|outpost|valley/.test(t) ? 'ambient_jungle'
      : /snow|alpine|ice/.test(t) ? 'ambient_snow'
        : /cave|catacomb|vault|underground/.test(t) ? 'ambient_cave'
          : /foundry|factory|industrial|cargo|bootcamp|city/.test(t) ? 'ambient_industrial'
            : /orbital|neon|space|scifi|future/.test(t) ? 'ambient_scifi'
              : 'ambient_wind';
    if (ambientName === name && ambientNode) return;
    stopAmbient();
    if (volumes.muted) return;
    if (!audioCtx) init();
    const go = function (tries) {
      if (!audioCtx) return;
      if (!buffers[name]) { if (tries < 20) setTimeout(function () { go(tries + 1); }, 250); return; }
      try {
        const src = audioCtx.createBufferSource();
        src.buffer = buffers[name];
        src.loop = true;
        const g = audioCtx.createGain();
        g.gain.setValueAtTime(0.0001, audioCtx.currentTime);
        g.gain.linearRampToValueAtTime(volumes.master * volumes.ambient * 0.35, audioCtx.currentTime + 1.5);
        src.connect(g);
        g.connect(getOut());
        src.start(0);
        ambientNode = { src: src, gain: g };
        ambientName = name;
      } catch (_) {}
    };
    go(0);
  }

  function stopAmbient() {
    if (!ambientNode || !audioCtx) { ambientNode = null; ambientName = null; return; }
    try {
      const t = audioCtx.currentTime;
      ambientNode.gain.gain.cancelScheduledValues(t);
      ambientNode.gain.gain.setValueAtTime(ambientNode.gain.gain.value, t);
      ambientNode.gain.gain.linearRampToValueAtTime(0.0001, t + 0.6);
      ambientNode.src.stop(t + 0.65);
    } catch (_) {}
    ambientNode = null;
    ambientName = null;
  }

  return {
    init,
    play,
    setLoop,
    stopAllLoops,
    startAmbient,
    stopAmbient,
    setListener,
    playDeathScream,
    setVolume,
    getVolumes,
    toggleMute
  };
})();
