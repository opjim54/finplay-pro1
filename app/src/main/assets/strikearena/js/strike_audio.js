/**
 * FinPlay Strike Arena — Multi-Channel Audio Engine
 * Loads packaged WAV sound effects from `assets/strikearena/audio/` with WebAudio buffer cache,
 * distance-based spatial attenuation, and independent volume sliders for:
 * Master, Music, SFX, Weapon Sounds, Voice Chat, and Ambient Sounds.
 */
window.StrikeAudio = (function () {
  'use strict';

  const STORAGE_KEY = 'finplay_strike_audio_v1';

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

  const SOUND_FILES = [
    'pistol_fire',
    'smg_fire',
    'rifle_fire',
    'shotgun_fire',
    'sniper_fire',
    'lmg_fire',
    'rocket_fire',
    'energy_fire',
    'flamethrower_loop',
    'melee_slash',
    'reload_clip',
    'empty_click',
    'bullet_impact',
    'grenade_throw',
    'grenade_bounce',
    'explosion_blast',
    'jetpack_thrust',
    'footstep',
    'jump',
    'pickup_item',
    'kill_confirm',
    'victory_fanfare',
    'defeat_cue',
    'ui_click'
  ];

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

  function init() {
    if (!audioCtx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (AC) {
        audioCtx = new AC();
      }
    }
    if (audioCtx && audioCtx.state === 'suspended') {
      audioCtx.resume().catch(function () {});
    }
    SOUND_FILES.forEach(function (name) {
      if (buffers[name] || htmlAudioPool[name]) return;
      const url = 'audio/' + name + '.wav';
      if (audioCtx) {
        fetch(url)
          .then(function (r) { return r.arrayBuffer(); })
          .then(function (ab) { return audioCtx.decodeAudioData(ab); })
          .then(function (buf) { buffers[name] = buf; })
          .catch(function () {
            htmlAudioPool[name] = new Audio(url);
          });
      } else {
        htmlAudioPool[name] = new Audio(url);
      }
    });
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

      formantMix.connect(audioCtx.destination);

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
  function play(name, category, distancePx) {
    if (name === 'enemy_death_scream') {
      playDeathScream(distancePx, category === 'explosion');
      return;
    }
    if (volumes.muted) return;
    if (!audioCtx) init();
    if (audioCtx && audioCtx.state === 'suspended') {
      audioCtx.resume().catch(function () {});
    }

    const catVol = category === 'weapon'
      ? volumes.weapon
      : category === 'ambient'
        ? volumes.ambient
        : volumes.sfx;

    let distGain = 1.0;
    if (typeof distancePx === 'number' && distancePx > 100) {
      distGain = Math.max(0.12, 1.0 - (distancePx - 100) / 1700);
    }

    const finalGain = Math.max(0, Math.min(1, volumes.master * catVol * distGain));
    if (finalGain <= 0.01) return;

    if (audioCtx && buffers[name]) {
      try {
        const src = audioCtx.createBufferSource();
        src.buffer = buffers[name];
        // Slight pitch variation for natural combat feel
        if (category === 'weapon' || name === 'footstep') {
          src.playbackRate.value = 0.94 + Math.random() * 0.12;
        }
        const gainNode = audioCtx.createGain();
        gainNode.gain.value = finalGain;
        src.connect(gainNode);
        gainNode.connect(audioCtx.destination);
        src.start(0);
        return;
      } catch (_) {}
    }

    const fallback = htmlAudioPool[name];
    if (fallback) {
      try {
        const clone = fallback.cloneNode();
        clone.volume = finalGain;
        clone.play().catch(function () {});
      } catch (_) {}
    }
  }

  return {
    init,
    play,
    playDeathScream,
    setVolume,
    getVolumes,
    toggleMute
  };
})();
