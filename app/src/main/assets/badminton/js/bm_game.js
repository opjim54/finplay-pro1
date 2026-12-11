/*
 * FinPlay Badminton Pro — game shell: renderer, lobby stage, match presentation, camera,
 * controls (buttons + gestures + keyboard), practice drills, career, online glue, results.
 */
(function (root) {
  'use strict';
  var THREE = root.THREE, C = root.BMCore, W = root.BMWorld, A = root.BMAthlete, UI = root.BMUI, Hud = root.BMHud, Host = root.BMHost, Store = root.BMStore;
  var Plan = root.BMPlan;
  function $(id) { return document.getElementById(id); }
  function clamp(v, a, b) { return v < a ? a : (v > b ? b : v); }
  function lerp(a, b, t) { return a + (b - a) * t; }
  function damp(a, b, k, dt) { return lerp(a, b, 1 - Math.exp(-k * dt)); }

  // Pre-allocated scratch objects to guarantee zero GC stalls per frame
  var _vLook = new THREE.Vector3();
  var _vHand = new THREE.Vector3();
  var _vDir = new THREE.Vector3();
  var _vUnitZ = new THREE.Vector3(0, 0, 1);
  var _vCamPos = new THREE.Vector3();
  var _vCamLook = new THREE.Vector3();
  var _vProj = new THREE.Vector3();
  var _qTarget = new THREE.Quaternion();
  var _eShuttle = new THREE.Euler();
  var _shArr = [0, 0, 0];

  // Original opponents (invented names & looks)
  var OPPONENTS = [
    { name: 'Rafi Kamal', app: { gender: 'm', body: 'athletic', skin: 3, face: 1, hair: 'short', hairColor: 0, jersey: 2, shorts: 0, shoes: 1, socks: 0, number: 9, racket: 'power', wristband: 4 } },
    { name: 'Lena Holm', app: { gender: 'f', body: 'lean', skin: 0, face: 2, hair: 'ponytail', hairColor: 4, jersey: 3, shorts: 1, shoes: 2, socks: 0, number: 3, racket: 'light', headband: '#0e7c66' } },
    { name: 'Kenji Arata', app: { gender: 'm', body: 'lean', skin: 1, face: 4, hair: 'spiky', hairColor: 0, jersey: 1, shorts: 2, shoes: 0, socks: 1, number: 11, racket: 'speed' } },
    { name: 'Amara Osei', app: { gender: 'f', body: 'athletic', skin: 5, face: 3, hair: 'bun', hairColor: 0, jersey: 4, shorts: 0, shoes: 3, socks: 0, number: 21, racket: 'control' } },
    { name: 'Diego Ruiz', app: { gender: 'm', body: 'strong', skin: 2, face: 5, hair: 'curly', hairColor: 1, jersey: 6, shorts: 0, shoes: 1, socks: 1, number: 88, racket: 'carbon', accessory: 'sport_glasses' } },
    { name: 'Mei Tan', app: { gender: 'f', body: 'lean', skin: 1, face: 0, hair: 'long', hairColor: 0, jersey: 5, shorts: 0, shoes: 4, socks: 0, number: 1, racket: 'light' } },
    { name: 'Arjun Mehta', app: { gender: 'm', body: 'athletic', skin: 3, face: 3, hair: 'side', hairColor: 0, jersey: 7, shorts: 0, shoes: 2, socks: 0, number: 10, racket: 'speed', headband: '#ffffff' } },
    { name: 'Sofia Berg', app: { gender: 'f', body: 'athletic', skin: 0, face: 5, hair: 'ponytail', hairColor: 5, jersey: 0, shorts: 1, shoes: 0, socks: 2, number: 7, racket: 'control' } }
  ];
  var LEVEL_FROM_ACC = function (acc) { return acc < 45 ? 0 : acc < 60 ? 1 : acc < 75 ? 2 : acc < 90 ? 3 : 4; };
  var BUTTON_SERVE = { SMASH: 'SERVE_FLICK', CLEAR: 'SERVE_HIGH', DROP: 'SERVE_LOW', NET: 'SERVE_BACKHAND', DRIVE: 'SERVE_FLICK', SPECIAL: 'SERVE_HIGH' };

  var G = {
    hostInfo: { uid: 'local', name: '', coins: 0, isBn: false, photo: '' },
    state: 'loading', athletes: {}, input: { jx: 0, jy: 0, keys: {} }, cam: {}, replayBuf: [], tPrev: 0,
    audio: new root.BMAudio(),

    // ============================================================ boot
    boot: function () {
      var self = this;
      this.setLoad(10, 'Starting renderer…');
      var canvas = $('bm-canvas');
      var q = this.detectQuality();
      this.quality = q;
      try {
        this.renderer = new THREE.WebGLRenderer({ canvas: canvas, antialias: q !== 'low', powerPreference: 'high-performance' });
      } catch (e) { $('load-msg').textContent = 'WebGL is not available on this device.'; return; }
      var r = this.renderer;
      r.setPixelRatio(Math.min(window.devicePixelRatio || 1, q === 'high' ? 1.5 : (q === 'med' ? 1.15 : 1.0)));
      r.outputEncoding = THREE.sRGBEncoding;
      r.toneMapping = THREE.ACESFilmicToneMapping; r.toneMappingExposure = 1.05;
      r.shadowMap.enabled = q === 'high'; r.shadowMap.type = THREE.PCFSoftShadowMap;
      this.scene = new THREE.Scene();
      this.camera = new THREE.PerspectiveCamera(50, 1, 0.1, 200);
      this.envTex = W.makeEnvironment(r);
      this.scene.environment = this.envTex;
      this.clock = new THREE.Clock();
      window.addEventListener('resize', function () { self.resize(); });
      this.resize();
      this.setLoad(35, 'Loading profile…');
      Store.load(this.hostInfo.uid);
      UI.init(this);
      this.bindControls();
      this.setLoad(55, 'Building the arena…');
      setTimeout(function () {
        self.previewStadium(Store.data.settings.stadium, Store.data.settings.surface);
        self.setLoad(85, 'Warming up the athletes…');
        self.enterLobby();
        self.setLoad(100, 'Ready');
        setTimeout(function () { $('loading').classList.add('fade'); }, 250);
        self.loop();
        // standalone (browser) testing: no host init within a moment
        setTimeout(function () { if (!self.hostInitDone) self.hostReady(); }, 900);
      }, 30);
    },
    setLoad: function (p, msg) { $('load-fill').style.width = p + '%'; if (msg) $('load-msg').textContent = msg; },
    detectQuality: function () {
      var s = Store.data && Store.data.settings && Store.data.settings.quality;
      if (s && s !== 'auto') return s;
      var mobile = /Android|iPhone|iPad|Mobile/i.test(navigator.userAgent);
      return mobile ? 'low' : 'high';
    },
    resize: function () {
      var w = window.innerWidth, h = window.innerHeight;
      this.renderer.setSize(w, h, false);
      this.camera.aspect = w / h;
      this.camera.fov = w / h < 1.5 ? 58 : 50;
      this.camera.updateProjectionMatrix();
      $('rotate-hint').classList.toggle('active', h > w);
      if (Hud.layout) Hud.apply();
    },

    // ============================================================ host API
    hostReady: function () { this.hostInitDone = true; UI.refreshLobby(); },
    hostInit: function (cfg) {
      cfg = cfg || {};
      this.hostInitDone = true;
      var uid = String(cfg.uid || 'local');
      this.hostInfo = { uid: uid, name: cfg.name || '', coins: cfg.coins || 0, isBn: !!cfg.isBn, photo: cfg.photoUrl || '', mode: cfg.mode || 'LOBBY', botAccuracy: cfg.botAccuracy || 65, format: cfg.format || '', entryFee: cfg.entryFee || 0 };
      if (Store.uid !== uid.replace(/[^a-zA-Z0-9_-]/g, '')) Store.load(uid);
      if (cfg.isBn != null && !Store.data._langSet) { Store.data.settings.lang = cfg.isBn ? 'bn' : 'en'; }
      if (this.hostInfo.name) Store.data.appearance.name = this.hostInfo.name;
      Store.save();
      this.applySettings();
      UI.applyI18n(); UI.refreshLobby(); this.refreshPreview(true);
      this.audio.setEnabled(cfg.soundOn !== false);
      if (cfg.room) this.startOnline(cfg.room);
      else if (this.hostInfo.mode === 'TOURNAMENT') {
        var lv = LEVEL_FROM_ACC(this.hostInfo.botAccuracy);
        var fmt = cfg.format && C.FORMATS[cfg.format] ? cfg.format : C.formatForDate(Date.now());
        this.startMatch({ mode: 'tournament', discipline: 'singles', format: fmt, stadium: 'championship', surface: 'tournament', level: lv });
      } else if (this.hostInfo.mode === 'BOT') {
        UI.showAISetup();
      }
    },
    hostUpdate: function (u) {
      if (u.coins != null) this.hostInfo.coins = u.coins;
      if (u.name) { this.hostInfo.name = u.name; Store.data.appearance.name = u.name; Store.save(); }
      UI.refreshLobby();
    },
    hostBack: function () {
      if (!$('modal').classList.contains('hidden')) { UI.closeModal(); return; }
      if (document.body.classList.contains('editing')) { $('he-done').click(); return; }
      if (this.replaying) { this.stopReplay(); return; }
      if (this.state === 'match') { this.setPaused(!this.paused); return; }
      if (this.state === 'result') { this.toLobby(); return; }
      Host.call('exitToArena');
    },

    applySettings: function () {
      var s = Store.data.settings;
      this.audio.setVolumes(s.vol);
      if (this.match) this.match.assist = s.assist;
      $('gesture-zone').classList.toggle('hidden', s.controls !== 'gestures' || this.state !== 'match');
      document.querySelectorAll('.shot').forEach(function (b) { b.style.visibility = s.controls === 'gestures' ? 'hidden' : ''; });
    },

    // ============================================================ stage
    previewStadium: function (id, surface) {
      if (!W.STADIUMS[id]) id = 'arena';
      if (this.stadium && this.stadium.id === id && this.surfaceId === surface) return;
      if (this.stadium) this.stadium.dispose();
      if (this.court) { this.scene.remove(this.court); this.court.traverse(function (o) { if (o.geometry) o.geometry.dispose(); if (o.material && o.material.map) o.material.map.dispose(); }); }
      this.stadium = W.buildStadium(id, this.scene, this.quality);
      this.court = W.buildCourt(surface);
      this.scene.add(this.court);
      this.scene.background = this.stadium.background || new THREE.Color(0x050a14);
      this.scene.fog = this.stadium.fog || null;
      this.surfaceId = surface;
      if (this.state === 'lobby') $('stage-label').textContent = W.STADIUMS[id].name + ' • ' + W.SURFACES[surface].name;
    },

    clearAthletes: function () {
      var self = this;
      Object.keys(this.athletes).forEach(function (k) { self.scene.remove(self.athletes[k].root); self.athletes[k].dispose(); });
      this.athletes = {};
    },

    refreshPreview: function (force) {
      if (this.state !== 'lobby') return;
      var self = this;
      clearTimeout(this._prevT);
      this._prevT = setTimeout(function () {
        self.clearAthletes();
        var ap = Object.assign({}, Store.data.appearance, { name: self.hostInfo.name || Store.data.appearance.name });
        var a = new A.Athlete(ap);
        self.scene.add(a.root);
        self.athletes.preview = a;
        self.previewT = 0;
      }, force ? 0 : 60);
    },

    enterLobby: function () {
      this.state = 'lobby';
      this.match = null; this.net = null; this.practice = null;
      $('lobby').classList.remove('hidden'); $('hud').classList.add('hidden');
      $('result').classList.add('hidden'); $('pause-menu').classList.add('hidden'); $('break-card').classList.add('hidden');
      this.hideShuttle();
      this.audio.stopCrowd();
      if (this.stadium && this.stadium.group.rotation.y !== 0) this.stadium.group.rotation.y = 0;
      var s = Store.data.settings;
      this.previewStadium(UI.stadiumUnlocked(s.stadium) ? s.stadium : 'arena', s.surface);
      this.refreshPreview(true);
      UI.refreshLobby();
    },
    toLobby: function () {
      this.audio.ui('click');
      this.paused = false;
      if (this.net && this.match && !this.match.rules.matchOver) Host.call('leaveOnlineRoom');
      this.enterLobby();
    },

    // ============================================================ shuttle visuals
    ensureShuttle: function (theme) {
      if (this.shuttle && this.shuttleTheme === theme) return;
      if (this.shuttle) this.scene.remove(this.shuttle);
      this.shuttleTheme = theme;
      this.shuttle = W.buildShuttle(theme); this.shuttle.scale.setScalar(1.9);
      this.scene.add(this.shuttle);
      if (!this.shadowBlob) {
        var c = W.canvas(64, 64), x = c.getContext('2d'); var g = x.createRadialGradient(32, 32, 2, 32, 32, 30);
        g.addColorStop(0, 'rgba(0,0,0,0.55)'); g.addColorStop(1, 'rgba(0,0,0,0)'); x.fillStyle = g; x.fillRect(0, 0, 64, 64);
        this.shadowBlob = new THREE.Mesh(new THREE.PlaneGeometry(0.34, 0.34), new THREE.MeshBasicMaterial({ map: new THREE.CanvasTexture(c), transparent: true, depthWrite: false }));
        this.shadowBlob.rotation.x = -Math.PI / 2; this.scene.add(this.shadowBlob);
        this.landRing = new THREE.Mesh(new THREE.RingGeometry(0.16, 0.22, 32), new THREE.MeshBasicMaterial({ color: 0x38bdf8, transparent: true, opacity: 0.8, depthWrite: false }));
        this.landRing.rotation.x = -Math.PI / 2; this.landRing.position.y = 0.012; this.scene.add(this.landRing);
        // trail
        this.trailN = 26;
        var tg = new THREE.BufferGeometry();
        tg.setAttribute('position', new THREE.Float32BufferAttribute(new Float32Array(this.trailN * 3), 3));
        var cols = new Float32Array(this.trailN * 3); for (var i = 0; i < this.trailN; i++) { var a = 1 - i / this.trailN; cols[i * 3] = a; cols[i * 3 + 1] = a; cols[i * 3 + 2] = a; }
        tg.setAttribute('color', new THREE.Float32BufferAttribute(cols, 3));
        this.trail = new THREE.Line(tg, new THREE.LineBasicMaterial({ vertexColors: true, transparent: true, opacity: 0.7, blending: THREE.AdditiveBlending, depthWrite: false }));
        this.trail.frustumCulled = false; this.scene.add(this.trail);
        this.trailCount = 0;
        // hit sparks (pooled)
        var sg = new THREE.BufferGeometry(); this.sparkN = 40;
        sg.setAttribute('position', new THREE.Float32BufferAttribute(new Float32Array(this.sparkN * 3), 3));
        this.sparks = new THREE.Points(sg, new THREE.PointsMaterial({ color: 0xfff6d6, size: 0.05, transparent: true, opacity: 0, depthWrite: false, blending: THREE.AdditiveBlending }));
        this.sparks.frustumCulled = false; this.scene.add(this.sparks);
        this.sparkV = new Float32Array(this.sparkN * 3); this.sparkLife = 0;
      }
      this.shuttleQ = new THREE.Quaternion();
    },
    hideShuttle: function () {
      if (this.shuttle) this.shuttle.visible = false;
      if (this.shadowBlob) { this.shadowBlob.visible = false; this.landRing.visible = false; this.trail.visible = false; }
      $('timing-ring').style.display = 'none';
    },
    burstSparks: function (p, power) {
      var pos = this.sparks.geometry.attributes.position;
      for (var i = 0; i < this.sparkN; i++) {
        pos.setXYZ(i, p[0], p[1], p[2]);
        var a = Math.random() * 6.283, b = Math.random() * 3.14, sp = (0.6 + Math.random() * 1.8) * (0.5 + power);
        this.sparkV[i * 3] = Math.cos(a) * Math.sin(b) * sp; this.sparkV[i * 3 + 1] = Math.cos(b) * sp; this.sparkV[i * 3 + 2] = Math.sin(a) * Math.sin(b) * sp;
      }
      pos.needsUpdate = true; this.sparkLife = 0.35; this.sparks.material.opacity = 0.9;
    },

    // ============================================================ match setup
    makeOpponent: function (seed, level) {
      var o = OPPONENTS[Math.abs(seed) % OPPONENTS.length];
      return { name: o.name, app: Object.assign(A.defaultAppearance(), o.app, { name: o.name.split(' ')[1] || o.name }) };
    },

    startMatch: function (cfg) {
      var s = Store.data.settings;
      cfg = Object.assign({ mode: 'ai', discipline: s.discipline, format: s.format, stadium: s.stadium, surface: s.surface, level: s.difficulty }, cfg);
      this.matchCfg = cfg;
      UI.closeModal();
      this.audio.resume();
      this.previewStadium(cfg.stadium, cfg.surface);
      this.clearAthletes();
      var seed = (Date.now() & 0xffff) ^ 0x5a5a;
      var me = Object.assign({}, Store.data.appearance, { name: this.hostInfo.name || Store.data.appearance.name || 'YOU' });
      var players;
      if (cfg.players) players = cfg.players;
      else if (cfg.discipline === 'doubles') {
        var o1 = this.makeOpponent(seed, cfg.level), o2 = this.makeOpponent(seed + 3, cfg.level), pt = this.makeOpponent(seed + 5, cfg.level);
        players = [
          { id: 0, side: 0, kind: 'human', name: me.name, appearance: me },
          { id: 1, side: 0, kind: 'ai', level: Math.max(2, cfg.level), name: pt.name, appearance: pt.app },
          { id: 2, side: 1, kind: 'ai', level: cfg.level, name: o1.name, appearance: o1.app },
          { id: 3, side: 1, kind: 'ai', level: cfg.level, name: o2.name, appearance: o2.app }
        ];
      } else {
        var op = cfg.opponent || this.makeOpponent(seed, cfg.level);
        players = [{ id: 0, side: 0, kind: 'human', name: me.name, appearance: me }, { id: 1, side: 1, kind: 'ai', level: cfg.level, name: op.name, appearance: op.app }];
      }
      var m = new root.BMMatch({
        discipline: cfg.discipline, format: cfg.format, mode: cfg.mode, players: players, seed: seed, assist: s.assist,
        introSeconds: cfg.practice ? 0.6 : 4.2, firstServer: cfg.firstServer || 0, online: !!cfg.online, bodyHits: !cfg.practice && !cfg.online, practice: cfg.practice || null
      });
      this.match = m;
      this.localId = cfg.localId != null ? cfg.localId : 0;
      var self = this;
      m.players.forEach(function (p) {
        var ap = p.appearance || self.makeOpponent(p.id).app;
        var a = new A.Athlete(ap);
        a.onStep = function (foot, speed, lunge) {
          if (self.state !== 'match') return;
          var pan = clamp((p.x - self.camera.position.x) / 8, -1, 1);
          self.audio.step(pan, lunge || speed > 3.5);
          if (speed > 2.2 || lunge) self.audio.squeak(pan);
        };
        self.scene.add(a.root); self.athletes[p.id] = a;
      });
      var theme = (cfg.online && cfg.ranked) ? 'classic' : (Store.data.shuttleTheme || 'classic');
      this.ensureShuttle(theme);
      this.state = 'match'; this.paused = false; this.replayBuf = []; this.lastScoreKey = '';
      this.camMode = 'intro'; this.camT = 0; this.stadium.group.rotation.y = 0; this.lastEnds = false;
      $('lobby').classList.add('hidden'); $('hud').classList.remove('hidden'); $('result').classList.add('hidden');
      $('net-quality').classList.toggle('hidden', !cfg.online);
      $('btn-voice').classList.toggle('hidden', !cfg.online);
      $('btn-chat').classList.toggle('hidden', !cfg.online && cfg.mode !== 'ai');
      Hud.load(); this.applySettings();
      this.updateScorebug(true);
      $('sb-format').textContent = m.rules.format.label.split(' ')[0] + (m.discipline === 'doubles' ? ' • Doubles' : '');
      this.audio.startCrowd(W.STADIUMS[cfg.stadium].crowd);
      if (!cfg.practice) {
        this.audio.announce(m.discipline === 'doubles' ? 'Ladies and gentlemen, doubles. Love all, play.' : 'On my right, ' + m.players[0].name + '. On my left, ' + m.players[1].name + '. Love all, play.');
        this.audio.cheer(0.7);
      }
      m.onLocalHit = function (evt, p) { if (self.net && p.kind === 'human') self.net.localHit(evt); };
      m.onLocalRallyEnd = function (pt) { if (self.net) self.net.localRallyEnd(pt); };
      if (cfg.online) m.onlineShouldWait = function (f) { return self.net.shouldWait(f); };
      this.matchStartAt = performance.now();
      this.hint(cfg.practice ? '' : 'Move with the joystick • tap a shot as the ring closes');
      return m;
    },

    // ============================================================ loop
    loop: function () {
      var self = this;
      requestAnimationFrame(function () { self.loop(); });
      var dt = Math.min(0.05, this.clock.getDelta());
      if (this.state === 'lobby') this.updateLobby(dt);
      else if (this.state === 'match' || this.state === 'result') this.updateMatch(dt);
      if (this.stadium) this.stadium.update(dt);
      if (this.sparkLife > 0) this.updateSparks(dt);
      this.renderer.render(this.scene, this.camera);
    },

    updateLobby: function (dt) {
      var a = this.athletes.preview; if (!a) return;
      this.previewT = (this.previewT || 0) + dt;
      var t = this.previewT;
      // shadow-swing warm-up loop: idle -> overhead -> idle -> drive
      var cyc = t % 6.0, sw = null;
      if (cyc > 2.0 && cyc < 2.9) sw = { family: 'over', hand: 'fore', start: t - (cyc - 2.0), contactTime: t - (cyc - 2.0) + 0.42, end: t - (cyc - 2.0) + 0.9 };
      if (cyc > 4.4 && cyc < 5.1) sw = { family: 'side', hand: cyc > 4.75 ? 'fore' : 'fore', start: t - (cyc - 4.4), contactTime: t - (cyc - 4.4) + 0.3, end: t - (cyc - 4.4) + 0.7 };
      var sway = Math.sin(t * 0.7) * 0.06;
      a.update(dt, { x: sway, z: 4.2, vx: Math.cos(t * 0.7) * 0.04, vz: 0, yaw: 0.25 + Math.sin(t * 0.3) * 0.25, time: t, swing: sw, look: null, crouch: 0.07 });
      var ang = Math.sin(t * 0.15) * 0.35;
      this.camera.position.set(Math.sin(ang) * 3.6 + 0.7, 1.55, 4.2 + Math.cos(ang) * 3.6);
      this.camera.lookAt(0.75, 1.05, 4.2);
    },

    updateMatch: function (dt) {
      var m = this.match; if (!m) return;
      if (this.replaying) { this.updateReplay(dt); return; }
      var paused = this.paused || this.state === 'result';
      if (!paused) {
        this.applyInput();
        if (this.net) this.driveRemotePlayers();
        if (this.practice) this.practice.update(dt);
        m.update(dt);
        this.handleEvents(m.drainEvents());
      }
      // athletes
      var self = this, sh = this.shuttlePos();
      m.players.forEach(function (p) {
        var a = self.athletes[p.id]; if (!a) return;
        var sw = p.swing || null;
        var lookVec = sh ? _vLook.set(sh[0], sh[1], sh[2]) : null;
        var drive = { x: p.x, z: p.z, vx: p.vx, vz: p.vz, yaw: p.facing, time: m.time, swing: null, look: lookVec, crouch: 0.1 };
        if (sw) drive.swing = { family: sw.family, hand: sw.hand, start: sw.start, contactTime: sw.contactTime, end: sw.end, jump: sw.jump, lunge: sw.lunge, serve: sw.serve, contactWorld: sw.plan ? sw.plan.p : (sw.contactWorld || null) };
        if (m.phase === 'pointOver' || m.phase === 'pointOverFinal' || m.phase === 'break' || m.phase === 'matchOver') drive.crouch = 0.03;
        a.tickModes(dt);
        if (!paused || self.state === 'result') a.update(paused && self.state !== 'result' ? 0 : dt, drive);
      });
      this.updateShuttleVisual(dt);
      this.updateHudDynamic(dt);
      this.updateCamera(dt);
      this.recordReplay();
      if (this.net) $('net-quality').textContent = this.net.connectionLabel();
      if (m.matchStart && !paused) { var secs = Math.max(0, Math.floor(m.time - m.matchStart)); $('sb-timer').textContent = ('0' + Math.floor(secs / 60)).slice(-2) + ':' + ('0' + secs % 60).slice(-2); }
    },

    shuttlePos: function () {
      var m = this.match; if (!m) return null;
      var f = m.flight;
      if (f && !f.done) {
        var a = Plan.at(f.path, f.step), b = Plan.at(f.path, f.step + 1), t = clamp(f.acc * C.SIM_HZ, 0, 1);
        _shArr[0] = lerp(a[0], b[0], t);
        _shArr[1] = lerp(a[1], b[1], t);
        _shArr[2] = lerp(a[2], b[2], t);
        return _shArr;
      }
      if (f && f.done) {
        var e = f.path.end;
        _shArr[0] = e.x;
        _shArr[1] = e.type === 'net' ? Math.max(0.02, e.y * 0) : 0.02;
        _shArr[2] = e.z;
        return _shArr;
      }
      // in the server's hand
      if (m.phase === 'preServe' || m.phase === 'serving' || m.phase === 'intro') {
        var srv = m.phase === 'intro' ? m.players[0] : m.serverPlayer();
        var a2 = this.athletes[srv.id];
        if (a2 && (m.phase !== 'serving' || !srv.swing || m.time < srv.swing.contactTime)) {
          a2.armL.hand.getWorldPosition(_vHand);
          _shArr[0] = _vHand.x; _shArr[1] = _vHand.y - 0.02; _shArr[2] = _vHand.z;
          return _shArr;
        }
      }
      return null;
    },

    updateShuttleVisual: function (dt) {
      var p = this.shuttlePos(), m = this.match;
      if (!p) { this.hideShuttle(); return; }
      var s = this.shuttle; s.visible = true;
      s.position.set(p[0], p[1], p[2]);
      var f = m.flight;
      if (f && !f.done) {
        var a = Plan.at(f.path, Math.max(0, f.step - 1)), b = Plan.at(f.path, f.step + 1);
        _vDir.set(b[0] - a[0], b[1] - a[1], b[2] - a[2]);
        if (_vDir.lengthSq() > 1e-8) {
          _vDir.normalize();
          _qTarget.setFromUnitVectors(_vUnitZ, _vDir);
          // after a hit the skirt leads briefly and the shuttle flips over (cork-first stabilisation)
          var age = m.time - f.startTime;
          var rate = age < 0.06 ? 4 : 26;
          this.shuttleQ.slerp(_qTarget, 1 - Math.exp(-rate * dt));
          s.quaternion.copy(this.shuttleQ);
        }
        // trail for fast shots without allocating arrays per frame
        var spd = Math.sqrt(f.v0[0] * f.v0[0] + f.v0[1] * f.v0[1] + f.v0[2] * f.v0[2]);
        this.trail.visible = spd > 20 && (m.time - f.startTime) < 1.0;
        if (this.trail.visible) {
          var pos = this.trail.geometry.attributes.position;
          var arr = pos.array;
          if (this.trailCount === 0) {
            for (var k = 0; k < this.trailN; k++) {
              arr[k * 3] = p[0]; arr[k * 3 + 1] = p[1]; arr[k * 3 + 2] = p[2];
            }
            this.trailCount = this.trailN;
          } else {
            for (var i = this.trailN - 1; i > 0; i--) {
              arr[i * 3] = arr[(i - 1) * 3];
              arr[i * 3 + 1] = arr[(i - 1) * 3 + 1];
              arr[i * 3 + 2] = arr[(i - 1) * 3 + 2];
            }
            arr[0] = p[0]; arr[1] = p[1]; arr[2] = p[2];
          }
          pos.needsUpdate = true;
        } else {
          this.trailCount = 0;
        }
      } else {
        this.trail.visible = false; this.trailCount = 0;
        if (f && f.done) { _eShuttle.set(-0.3, 0.6, 0); s.quaternion.setFromEuler(_eShuttle); this.shuttleQ.copy(s.quaternion); }
        else { _eShuttle.set(Math.PI / 2, 0, 0); s.quaternion.setFromEuler(_eShuttle); this.shuttleQ.copy(s.quaternion); }
      }
      this.shadowBlob.visible = true;
      this.shadowBlob.position.set(p[0], 0.011, p[2]);
      var hs = clamp(1 - p[1] / 9, 0.25, 1); this.shadowBlob.scale.setScalar(0.6 + (1 - hs) * 1.2); this.shadowBlob.material.opacity = hs;
      // landing marker for shots coming to the local player
      var me = m.byId(this.localId);
      var showLand = Store.data.settings.showLanding && f && !f.done && me && f.side !== me.side && !this.practiceHidesMarker;
      this.landRing.visible = !!showLand;
      if (showLand) { var e = f.path.end; this.landRing.position.x = e.x; this.landRing.position.z = e.z; this.landRing.material.color.setHex(C.isInCourt(e.x, e.z, me.side, m.discipline) ? 0x38bdf8 : 0xf87171); }
    },

    updateSparks: function (dt) {
      this.sparkLife -= dt;
      var pos = this.sparks.geometry.attributes.position;
      for (var i = 0; i < this.sparkN; i++) {
        this.sparkV[i * 3 + 1] -= 3 * dt;
        pos.setXYZ(i, pos.getX(i) + this.sparkV[i * 3] * dt, pos.getY(i) + this.sparkV[i * 3 + 1] * dt, pos.getZ(i) + this.sparkV[i * 3 + 2] * dt);
      }
      pos.needsUpdate = true; this.sparks.material.opacity = Math.max(0, this.sparkLife / 0.35);
    },

    // ============================================================ camera
    updateCamera: function (dt) {
      var m = this.match, cam = this.camera, s = Store.data.settings;
      var me = m.byId(this.localId) || m.players[0];
      var ss = C.sideSign(me.side);
      var sh = this.shuttlePos() || _shArr;
      if (!this.shuttlePos()) { sh[0] = me.x; sh[1] = 1; sh[2] = me.z; }
      var sens = 1.5 + s.camSens * 4.5;
      var pos = _vCamPos, look = _vCamLook;
      if (!this.cam.pos) { this.cam.pos = new THREE.Vector3(0, 8, 14); this.cam.look = new THREE.Vector3(0, 0.5, 0); }
      this.camT += dt;
      var mode = this.camMode;
      if (m.phase === 'intro' && mode === 'intro') {
        var a = this.camT * 0.35 + 0.6;
        pos.set(Math.sin(a) * 6.2, 4.6 + Math.sin(this.camT * 0.5) * 0.6, Math.cos(a) * 11.5 * ss);
        look.set(0, 1, 0);
        this.cam.pos.copy(pos); this.cam.look.copy(look);
        cam.position.copy(pos); cam.lookAt(look); return;
      }
      if (mode === 'intro') this.camMode = 'main';
      if (m.phase === 'matchOver' || this.state === 'result') {
        var win = (m.rules.winner >= 0 ? m.sidePlayers(m.rules.winner)[0] : null) || me;
        var ang = this.camT * 0.3;
        pos.set(win.x + Math.sin(ang) * 4.2, 1.9, win.z + Math.cos(ang) * 4.2); look.set(win.x, 1.2, win.z);
      } else {
        // Stable court framing throughout rallies and point celebrations (no sudden zoom jumps)
        var cm = s.camera;
        var tx = clamp((sh[0] * 0.4 + me.x * 0.35), -2.2, 2.2);
        if (cm === 'high') { pos.set(tx * 0.3, 15.5, ss * 9.8); look.set(tx * 0.2, 0, -ss * 0.6); }
        else if (cm === 'dynamic') { pos.set(me.x * 0.55, 4.8, me.z + ss * 7.6); look.set(sh[0] * 0.35 + me.x * 0.25, Math.max(1.0, sh[1] * 0.28), -ss * 2.5); }
        else { pos.set(tx * 0.5, 7.4, ss * 13.4); look.set(tx * 0.3, Math.max(0.4, sh[1] * 0.2), -ss * 1.0); }
      }
      this.cam.pos.x = damp(this.cam.pos.x, pos.x, sens, dt); this.cam.pos.y = damp(this.cam.pos.y, pos.y, sens, dt); this.cam.pos.z = damp(this.cam.pos.z, pos.z, sens, dt);
      this.cam.look.x = damp(this.cam.look.x, look.x, sens * 1.4, dt); this.cam.look.y = damp(this.cam.look.y, look.y, sens * 1.4, dt); this.cam.look.z = damp(this.cam.look.z, look.z, sens * 1.4, dt);
      cam.position.copy(this.cam.pos);
      if (root.__bmCam) { cam.position.fromArray(root.__bmCam.pos); cam.lookAt(_vLook.fromArray(root.__bmCam.look)); return; }
      if (this.shake > 0) { this.shake = Math.max(0, this.shake - dt * 4); cam.position.x += (Math.random() - 0.5) * this.shake * 0.04; cam.position.y += (Math.random() - 0.5) * this.shake * 0.04; }
      cam.lookAt(this.cam.look);
    },

    // ============================================================ events
    handleEvents: function (evs) {
      var m = this.match, self = this;
      evs.forEach(function (e) {
        switch (e.type) {
          case 'hit': {
            var p = m.byId(e.id);
            var pan = clamp((e.contact[0] - self.camera.position.x) / 7, -1, 1);
            self.audio.hit(e.shot, e.quality, pan);
            self.burstSparks(e.contact, e.quality * (C.SHOTS[e.shot].attack ? 1 : 0.4));
            if (C.SHOTS[e.shot].attack) { self.shake = Math.min(1, 0.35 + e.speedKmh / 400); if (e.speedKmh > 220) { var sp = $('speed-pop'); sp.textContent = e.speedKmh + ' km/h'; sp.classList.remove('show'); void sp.offsetWidth; sp.classList.add('show'); } }
            if (p && p.id === self.localId && e.perfect) self.flashHint('PERFECT!', 700);
            self.stadium.crowd && e.rally > 6 && self.stadium.crowd.cheer(0.08);
            self.audio.setTension(Math.min(1, m.rallyHits / 18));
            // opponents split-step as the shot is struck
            m.players.forEach(function (o) { if (o.side !== e.side && self.athletes[o.id]) self.athletes[o.id].splitStep(); });
            if (self.practice && p && p.id === self.localId) self.practice.onPlayerHit(e);
            break;
          }
          case 'swingStart': case 'swingArmed': {
            var sp2 = m.byId(e.id); if (sp2) self.audio.whoosh(e.family === 'over' || e.family === 'jump' ? 0.9 : 0.5, clamp((sp2.x - self.camera.position.x) / 7, -1, 1));
            break;
          }
          case 'whiff': if (e.id === self.localId) self.flashHint('Too far — move closer!', 900); break;
          case 'land': {
            var lp = clamp((e.x - self.camera.position.x) / 7, -1, 1);
            if (e.kind === 'net') self.audio.netTouch(lp); else self.audio.land(lp);
            if (e.netCord) self.audio.oooh();
            break;
          }
          case 'bodyHit': self.audio.land(0); break;
          case 'point': self.onPoint(e.point); break;
          case 'break': self.onBreak(e); break;
          case 'serveReady': self.onServeReady(e); break;
          case 'matchOver': self.onMatchOver(); break;
        }
      });
    },

    onPoint: function (pt) {
      var m = this.match, me = m.byId(this.localId);
      this.camT = 0;
      this.audio.whistle();
      var mine = me && pt.winSide === me.side;
      var cls = pt.reason === 'WINNER' || pt.reason === 'ACE' ? 'win' : (/OUT/.test(pt.reason) ? 'out' : 'fault');
      var label = { WINNER: 'WINNER', ACE: 'ACE', OUT: 'OUT', SERVE_OUT: 'FAULT', NET: 'NET', SERVE_NET: 'FAULT', NOT_OVER: 'FAULT', CEILING: 'FAULT', BODY: 'FAULT', LET: 'LET' }[pt.reason] || pt.reason;
      this.notify(label, (mine ? '▲ Point to you' : '▼ Point to opponent') + ' — ' + pt.text + (pt.rally > 4 ? ' • ' + pt.rally + '-shot rally' : ''), cls);
      var crowdAmt = Math.min(1.3, 0.4 + pt.rally / 12);
      if (this.stadium.crowd) this.stadium.crowd.cheer(crowdAmt);
      if (pt.rally >= 8 || pt.reason === 'WINNER') this.audio.cheer(crowdAmt); else this.audio.applause(0.5);
      this.audio.setTension(0);
      // athletes react
      var self = this;
      m.players.forEach(function (p) {
        var a = self.athletes[p.id]; if (!a) return;
        a.setMode(p.side === pt.winSide ? (pt.ev.matchWon ? 'celebrate' : 'idle') : (pt.ev.matchWon ? 'dejected' : 'idle'));
      });
      if (pt.ev.matchWon) { var ws = m.sidePlayers(pt.winSide); ws.forEach(function (p) { self.athletes[p.id].setMode('celebrate'); }); }
      this.updateScorebug();
      // umpire call
      var sc = pt.ev.score, srv = pt.ev.server;
      var call;
      if (pt.ev.matchWon) call = 'Game, and match, ' + m.sidePlayers(pt.winSide)[0].name + '.';
      else if (pt.ev.gameWon) call = 'Game. ' + (pt.ev.games.length === 1 ? 'First game' : 'Second game') + ' won by ' + m.sidePlayers(pt.winSide)[0].name + '.';
      else call = (pt.ev.serviceOver ? 'Service over. ' : '') + this.scoreWords(sc[srv], sc[1 - srv]);
      var gp = this.gamePointCall(pt.ev);
      if (gp && !pt.ev.gameWon) call += ' ' + gp;
      this.audio.announce(call);
      if (this.practice) this.practice.onPoint && this.practice.onPoint(pt);
    },
    scoreWords: function (a, b) { var w = function (n) { return n === 0 ? 'love' : String(n); }; return a === b ? w(a) + ' all' : w(a) + ', ' + w(b); },
    gamePointCall: function (ev) {
      var f = this.match.rules.format, sc = ev.score, hi = Math.max(sc[0], sc[1]), lo = Math.min(sc[0], sc[1]);
      var gp = (hi >= f.points - 1 && hi > lo) || hi === f.cap - 1;
      if (!gp) return '';
      var leader = sc[0] > sc[1] ? 0 : 1;
      var g = this.match.rules.games.filter(function (x) { return x.winner === leader; }).length;
      return g >= this.match.rules.gamesToWin - 1 ? 'Match point.' : 'Game point.';
    },

    onBreak: function (e) {
      var m = this.match;
      var t = e.gameWon ? 'GAME ' + m.rules.games.length + ' — ' + m.rules.games[m.rules.games.length - 1].score.join('-') : (e.interval ? 'INTERVAL' : 'CHANGE OF ENDS');
      var sub = e.changeEnds ? 'Players change ends' : (e.interval ? 'Leader reached ' + m.rules.format.interval + ' points' : '');
      $('break-title').textContent = t; $('break-sub').textContent = sub;
      $('break-card').classList.remove('hidden');
      var self = this;
      $('break-skip').onclick = function () { self.audio.ui('click'); m.skipBreak(); };
      if (e.changeEnds) {
        this.audio.announce(e.gameWon ? 'Change ends.' : 'Change ends.');
        // visual change of ends: the venue turns around the court
        this.endsAnim = { from: this.stadium.group.rotation.y, to: m.rules.endsSwapped ? Math.PI : 0, t: 0 };
      }
      if (e.interval && !e.gameWon) this.audio.announce('Interval.');
    },

    onServeReady: function (e) {
      $('break-card').classList.add('hidden');
      var m = this.match, self = this;
      m.players.forEach(function (p) { var a = self.athletes[p.id]; if (a) { a.setMode('idle'); a.resetFeet(); } });
      if (this.endsAnim) { this.stadium.group.rotation.y = this.endsAnim.to; this.endsAnim = null; }
      var srv = m.serverPlayer();
      if (srv.id === this.localId && !(this.practice && this.practice.id !== 'serve')) this.hint(UI.t('serve') + ' (' + (m.rules.serveCourt() === 'R' ? 'right' : 'left') + ' court)');
      else this.hint('');
      this.updateScorebug();
      if (this.practice && this.practice.onServeReady) this.practice.onServeReady();
    },

    updateScorebug: function (force) {
      var m = this.match; if (!m) return;
      var r = m.rules, me = m.byId(this.localId) || m.players[0];
      var mySide = me.side;
      var names = [0, 1].map(function (sd) { return m.sidePlayers(sd).map(function (p) { return p.name.split(' ')[0]; }).join(' / '); });
      var order = [mySide, 1 - mySide];
      var key = r.score.join('-') + '|' + r.games.length + '|' + r.server;
      for (var i = 0; i < 2; i++) {
        var sd = order[i];
        $('sb-name-' + i).textContent = (i === 0 ? '★ ' : '') + names[sd];
        var gs = r.games.map(function (g) { return g.score[sd]; }).join(' ');
        $('sb-games-' + i).textContent = gs;
        var sc = $('sb-score-' + i);
        if (sc.textContent !== String(r.score[sd])) { sc.textContent = r.score[sd]; if (!force) { sc.classList.remove('bump'); void sc.offsetWidth; sc.classList.add('bump'); } }
        $('sb-row-' + i).classList.toggle('serving', r.server === sd && !r.matchOver);
      }
      $('sb-game').textContent = r.matchOver ? 'Final' : 'Game ' + (r.gameIndex + 1);
      if (key !== this.lastScoreKey) {
        this.lastScoreKey = key;
        this.stadium.setScore({ names: [names[0], names[1]], score: r.score, games: [r.gamesWon(0), r.gamesWon(1)], server: r.server, title: (this.matchCfg && this.matchCfg.mode === 'tournament') ? 'FYNPLAY TOURNAMENT' : 'FYNPLAY BADMINTON PRO' });
      }
    },

    notify: function (big, small, cls) {
      var n = $('notify'); n.innerHTML = '';
      var d = document.createElement('div'); d.className = 'note ' + (cls || ''); d.innerHTML = UI.esc(big) + (small ? '<small>' + UI.esc(small) + '</small>' : '');
      n.appendChild(d);
    },
    hint: function (t) { $('hud-hint').textContent = t || ''; },
    flashHint: function (t, ms) { var self = this; var prev = $('hud-hint').textContent; this.hint(t); clearTimeout(this._fh); this._fh = setTimeout(function () { self.hint(prev === t ? '' : ''); }, ms || 800); },

    // ============================================================ HUD dynamics
    updateHudDynamic: function (dt) {
      var m = this.match, s = Store.data.settings;
      this._hudTick = (this._hudTick || 0) + 1;
      var me = m.byId(this.localId);
      if (!me || this.state !== 'match') return;
      var ring = $('timing-ring'), dot = $('landing-dot');
      // contextual buttons
      if (this._hudTick % 5 === 0) {
        var ctx = m.contextFor(this.localId);
        this.ctx = ctx;
        var zone = ctx ? ctx.zone : null;
        var labels;
        if (zone === 'serve') labels = { SMASH: ['Flick', 'serve'], CLEAR: ['High', 'serve'], DROP: ['Low', 'serve'], NET: ['Backhand', 'low serve'], DRIVE: ['Flick', 'serve'], SPECIAL: ['High', 'serve'] };
        else if (zone === 'over') labels = { SMASH: ['Smash', ''], CLEAR: ['Clear', ''], DROP: ['Drop', ''], NET: ['Drop', 'tight'], DRIVE: ['Drive', ''], SPECIAL: ['Jump', 'smash'] };
        else if (zone === 'mid') labels = { SMASH: [ctx.nearNet ? 'Kill' : 'Drive', ''], CLEAR: ['Lift', ''], DROP: [ctx.nearNet ? 'Net' : 'Block', ''], NET: [ctx.nearNet ? 'Net' : 'Push', ''], DRIVE: ['Drive', ''], SPECIAL: ['Push', ''] };
        else if (zone === 'low') labels = { SMASH: ['Lift', ''], CLEAR: ['Lift', ''], DROP: ['Net', ''], NET: ['Net', ''], DRIVE: ['Counter', 'drive'], SPECIAL: ['Block', ''] };
        else labels = { SMASH: ['Smash', ''], CLEAR: ['Clear', ''], DROP: ['Drop', ''], NET: ['Net', ''], DRIVE: ['Drive', ''], SPECIAL: ['Jump', ''] };
        var suggest = zone === 'over' ? 'SMASH' : zone === 'mid' ? 'DRIVE' : zone === 'low' ? 'NET' : zone === 'serve' ? (m.discipline === 'doubles' ? 'DROP' : 'CLEAR') : null;
        var busy = me.swing && !me.swing.done;
        if (!this._shotCache) {
          this._shotCache = Array.prototype.map.call(document.querySelectorAll('.shot'), function (b) {
            return { el: b, k: b.getAttribute('data-btn'), b: b.querySelector('b'), small: b.querySelector('small') };
          });
        }
        for (var si = 0; si < this._shotCache.length; si++) {
          var sc = this._shotCache[si], L = labels[sc.k];
          if (sc.b && sc.b.textContent !== L[0]) sc.b.textContent = L[0];
          if (sc.small && sc.small.textContent !== L[1]) sc.small.textContent = L[1];
          sc.el.classList.toggle('dim', !zone || zone === 'none' || busy);
          sc.el.classList.toggle('suggest', sc.k === suggest && !busy);
        }
      }
      // timing ring: projected contact point, closes at the ideal press moment
      var showRing = s.timingRing && this.ctx && this.ctx.plan && !(me.swing && !me.swing.done);
      if (showRing) {
        var pl = this.ctx.plan;
        var windup = Plan.SWING[this.ctx.zone === 'over' ? 'over' : this.ctx.zone === 'mid' ? 'side' : 'under'];
        var tIdeal = (pl.n - m.flight.step) / C.SIM_HZ - windup;
        _vProj.set(pl.p[0], pl.p[1], pl.p[2]).project(this.camera);
        var x = (_vProj.x + 1) / 2 * window.innerWidth, y = (1 - _vProj.y) / 2 * window.innerHeight;
        var sc = clamp(1 + tIdeal * 3.2, 0.62, 3.2);
        ring.style.display = 'block'; ring.style.left = x + 'px'; ring.style.top = y + 'px'; ring.style.transform = 'scale(' + sc + ')';
        ring.classList.toggle('perfect', Math.abs(tIdeal) < 0.08);
      } else ring.style.display = 'none';
      dot.style.display = 'none';
      if (this.endsAnim) { this.endsAnim.t = Math.min(1, this.endsAnim.t + dt / 2.2); this.stadium.group.rotation.y = lerp(this.endsAnim.from, this.endsAnim.to, this.endsAnim.t * this.endsAnim.t * (3 - 2 * this.endsAnim.t)); }
    },

    // ============================================================ input
    bindControls: function () {
      var self = this;
      // joystick
      var joy = document.querySelector('#joystick'), knob = $('joy-knob'), jid = null, jc = null;
      joy.addEventListener('pointerdown', function (e) {
        if (document.body.classList.contains('editing')) return;
        jid = e.pointerId; joy.setPointerCapture(e.pointerId);
        var r = joy.getBoundingClientRect(); jc = { x: r.left + r.width / 2, y: r.top + r.height / 2, R: r.width / 2 };
        move(e);
      });
      function move(e) {
        if (e.pointerId !== jid || !jc) return;
        var dx = e.clientX - jc.x, dy = e.clientY - jc.y, d = Math.sqrt(dx * dx + dy * dy), R = jc.R * 0.72;
        if (d > R) { dx *= R / d; dy *= R / d; }
        knob.style.transform = 'translate(' + dx + 'px,' + dy + 'px)';
        var mag = Math.min(1, d / R);
        var dead = 0.12;
        var nx = dx / R, ny = -dy / R;
        if (mag < dead) { nx = 0; ny = 0; }
        self.input.jx = nx; self.input.jy = ny;
      }
      joy.addEventListener('pointermove', move);
      var end = function (e) { if (e.pointerId !== jid) return; jid = null; knob.style.transform = ''; self.input.jx = 0; self.input.jy = 0; };
      joy.addEventListener('pointerup', end); joy.addEventListener('pointercancel', end);
      // shot buttons
      document.querySelectorAll('.shot').forEach(function (b) {
        b.addEventListener('pointerdown', function (e) {
          if (document.body.classList.contains('editing')) return;
          e.preventDefault(); b.classList.add('pressed'); self.audio.resume();
          self.pressShot(b.getAttribute('data-btn'));
        });
        var up = function () { b.classList.remove('pressed'); };
        b.addEventListener('pointerup', up); b.addEventListener('pointerleave', up); b.addEventListener('pointercancel', up);
      });
      // gestures
      var gz = $('gesture-zone'), gs = null;
      gz.addEventListener('pointerdown', function (e) { gs = { x: e.clientX, y: e.clientY, t: performance.now(), id: e.pointerId }; gz.setPointerCapture(e.pointerId); self.audio.resume(); });
      gz.addEventListener('pointerup', function (e) {
        if (!gs || e.pointerId !== gs.id) return;
        var dx = e.clientX - gs.x, dy = e.clientY - gs.y, len = Math.sqrt(dx * dx + dy * dy), dur = performance.now() - gs.t;
        gs = null;
        var btn;
        var zone = self.ctx ? self.ctx.zone : null;
        if (len < 18) btn = zone === 'serve' ? 'DROP' : (zone === 'low' ? 'NET' : 'DRIVE');
        else if (-dy > Math.abs(dx) * 0.6) btn = (zone === 'over' ? (len > 140 || dur < 140 ? 'SMASH' : 'CLEAR') : 'CLEAR');
        else if (dy > Math.abs(dx) * 0.6) btn = zone === 'over' ? 'DROP' : 'NET';
        else btn = 'DRIVE';
        var aimX = clamp(dx / 160, -1, 1);
        var depth = clamp(-dy / 220, -1, 1);
        var power = clamp(len / 220, 0.3, 1);
        self.pressShot(btn, { x: aimX, depth: depth * power });
      });
      // pause / chat / voice
      $('btn-pause').onclick = function () { self.setPaused(true); };
      $('pm-resume').onclick = function () { self.setPaused(false); };
      $('pm-quit').onclick = function () { self.quitMatch(); };
      $('pm-settings').onclick = function () { $('pause-menu').classList.add('hidden'); UI.showSettings(true); };
      $('pm-hud').onclick = function () { $('pause-menu').classList.add('hidden'); self.openHudEditor(); };
      $('pm-replay').onclick = function () { $('pause-menu').classList.add('hidden'); self.startReplay(); };
      $('replay-exit').onclick = function () { self.stopReplay(); };
      $('res-lobby').onclick = function () { self.toLobby(); };
      $('res-rematch').onclick = function () { self.rematch(); };
      $('btn-voice').onclick = function () { Host.call('toggleVoicePanel'); };
      $('btn-chat').onclick = function () { $('quickchat').classList.toggle('hidden'); };
      var qc = $('quickchat');
      ['Ready!', 'Good game', 'Nice shot!', 'Well played', '🔥', '👏', '😅', '🏸'].forEach(function (t) {
        var b = document.createElement('button'); b.className = 'btn small'; b.textContent = t;
        b.onclick = function () { qc.classList.add('hidden'); self.chat('You', t); Host.call('sendQuickChat', t); };
        qc.appendChild(b);
      });
      // keyboard (desktop / emulator testing)
      window.addEventListener('keydown', function (e) {
        self.input.keys[e.code] = true;
        var map = { KeyJ: 'SMASH', KeyK: 'CLEAR', KeyL: 'DROP', KeyI: 'NET', KeyU: 'DRIVE', KeyO: 'SPECIAL', Space: 'CLEAR' };
        if (map[e.code] && !e.repeat) { self.audio.resume(); self.pressShot(map[e.code]); }
        if (e.code === 'Escape') self.hostBack();
      });
      window.addEventListener('keyup', function (e) { self.input.keys[e.code] = false; });
    },

    pressShot: function (btn, aimOverride) {
      var m = this.match; if (!m || this.state !== 'match' || this.paused || this.replaying) return;
      var me = m.byId(this.localId); if (!me) return;
      var aim = aimOverride || this.aimFromJoystick(me);
      if (m.phase === 'preServe') {
        if (!m.canServe(this.localId)) return;
        var r = m.press(this.localId, BUTTON_SERVE[btn] || 'SERVE_HIGH', aim);
        if (r.ok) this.hint('');
        return;
      }
      var extra = {};
      if (btn === 'SPECIAL') {
        var z = this.ctx ? this.ctx.zone : 'over';
        if (z === 'over') { btn = 'SMASH'; extra.jump = true; }
        else if (z === 'mid') btn = 'NET';
        else btn = 'DROP';
      }
      var res = m.press(this.localId, btn, aim, extra);
      if (!res.ok && res.why === 'nothing to hit') this.flashHint('Wait for the shuttle', 600);
    },

    aimFromJoystick: function (me) {
      // joystick at the moment of the stroke steers placement: left/right & depth
      var jx = this.input.jx, jy = this.input.jy;
      var kx = (this.input.keys.KeyD || this.input.keys.ArrowRight ? 1 : 0) - (this.input.keys.KeyA || this.input.keys.ArrowLeft ? 1 : 0);
      var ky = (this.input.keys.KeyW || this.input.keys.ArrowUp ? 1 : 0) - (this.input.keys.KeyS || this.input.keys.ArrowDown ? 1 : 0);
      if (!jx && !jy) { jx = kx; jy = ky; }
      return { x: clamp(jx, -1, 1), depth: clamp(jy, -1, 1) * 0.8 };
    },

    applyInput: function () {
      var m = this.match, me = m.byId(this.localId); if (!me || me.kind !== 'human') return;
      var jx = this.input.jx, jy = this.input.jy;
      var k = this.input.keys;
      var kx = (k.KeyD || k.ArrowRight ? 1 : 0) - (k.KeyA || k.ArrowLeft ? 1 : 0);
      var ky = (k.KeyW || k.ArrowUp ? 1 : 0) - (k.KeyS || k.ArrowDown ? 1 : 0);
      if (kx || ky) { jx = kx; jy = ky; }
      // camera-relative: up = towards the net, right = player's right
      var rs = C.rightSign(me.side), ss = C.sideSign(me.side);
      m.setInput(this.localId, jx * rs, -jy * ss);
    },

    driveRemotePlayers: function () {
      var m = this.match, f = m.flight;
      m.players.forEach(function (p) {
        if (p.kind !== 'remote') return;
        if (f && !f.done && f.side !== p.side && m.phase === 'rally') {
          var plan = Plan.planContact(f.path, p, f.step, 'auto', { canJump: true });
          p.aiMove = plan ? plan.stance : { x: f.path.end.x, z: f.path.end.z };
        } else if (m.phase === 'rally') p.aiMove = { x: 0, z: C.sideSign(p.side) * 3.5 };
        else p.aiMove = null;
      });
    },

    chat: function (who, text) {
      var f = $('chat-feed'); var d = document.createElement('div'); d.className = 'chat-msg'; d.textContent = who + ': ' + text; f.appendChild(d);
      setTimeout(function () { if (d.parentNode) d.parentNode.removeChild(d); }, 3600);
    },

    setPaused: function (p) {
      if (this.net && p) { this.toast('Online matches cannot be paused'); p = false; }
      this.paused = !!p;
      $('pause-menu').classList.toggle('hidden', !this.paused);
      if (this.match) this.match.paused = this.paused;
    },
    toast: function (t) { UI.toast(t); },
    openHudEditor: function () {
      var self = this, wasMatch = this.state === 'match';
      if (!wasMatch) { $('hud').classList.remove('hidden'); $('lobby').classList.add('hidden'); }
      Hud.load();
      Hud.open(function () {
        if (!wasMatch) { $('hud').classList.add('hidden'); $('lobby').classList.remove('hidden'); }
        else self.setPaused(true);
      });
    },

    quitMatch: function () {
      var m = this.match;
      $('pause-menu').classList.add('hidden');
      if (m && !m.rules.matchOver && !this.practice && this.matchCfg.mode !== 'ai' && this.matchCfg.mode !== 'career') {
        // forfeits in money/ranked modes are reported honestly as losses
        this.finishMatch(true);
        return;
      }
      this.paused = false;
      this.toLobby();
    },

    // ============================================================ replay
    recordReplay: function () {
      var m = this.match; if (!m || this.replaying) return;
      if (m.phase === 'serving' && this._lastPhase !== 'serving') this.replayBuf = [];
      this._lastPhase = m.phase;
      if (m.phase !== 'rally' && m.phase !== 'serving' && m.phase !== 'pointOver') return;
      this._recT = (this._recT || 0) + 1;
      if (this._recT % 2) return;
      var sh = this.shuttlePos();
      this.replayBuf.push({
        t: m.time, sh: sh, q: this.shuttle ? this.shuttle.quaternion.clone() : null,
        ps: m.players.map(function (p) { return { id: p.id, x: p.x, z: p.z, vx: p.vx, vz: p.vz, yaw: p.facing, sw: p.swing ? { family: p.swing.family, hand: p.swing.hand, start: p.swing.start, contactTime: p.swing.contactTime, end: p.swing.end, jump: p.swing.jump, lunge: p.swing.lunge, contactWorld: p.swing.plan ? p.swing.plan.p : null } : null }; })
      });
      if (this.replayBuf.length > 1800) this.replayBuf.shift();
    },
    startReplay: function () {
      if (this.replayBuf.length < 10) { this.toast('No rally to replay yet'); this.setPaused(true); return; }
      this.replaying = { i: 0, t: 0 };
      var self = this; Object.keys(this.athletes).forEach(function (k) { self.athletes[k].resetFeet(); });
      $('replay-bar').classList.remove('hidden'); $('hud').classList.add('hidden');
    },
    stopReplay: function () { this.replaying = null; $('replay-bar').classList.add('hidden'); $('hud').classList.remove('hidden'); this.setPaused(true); },
    updateReplay: function (dt) {
      var R = this.replaying, buf = this.replayBuf;
      R.t += dt * 0.5;
      var t0 = buf[0].t, i = R.i;
      while (i < buf.length - 1 && buf[i + 1].t - t0 <= R.t) i++;
      R.i = i;
      var fr = buf[i], self = this;
      fr.ps.forEach(function (p) {
        var a = self.athletes[p.id]; if (!a) return;
        a.update(dt * 0.5, { x: p.x, z: p.z, vx: p.vx, vz: p.vz, yaw: p.yaw, time: fr.t, swing: p.sw, look: fr.sh ? new THREE.Vector3(fr.sh[0], fr.sh[1], fr.sh[2]) : null, crouch: 0.1 });
      });
      if (fr.sh) { this.shuttle.visible = true; this.shuttle.position.set(fr.sh[0], fr.sh[1], fr.sh[2]); if (fr.q) this.shuttle.quaternion.copy(fr.q); this.shadowBlob.position.set(fr.sh[0], 0.011, fr.sh[2]); }
      var sh = fr.sh || [0, 1, 0];
      var cam = this.camera;
      cam.position.x = damp(cam.position.x, 9.5, 3, dt); cam.position.y = damp(cam.position.y, 2.6, 3, dt); cam.position.z = damp(cam.position.z, sh[2] * 0.7, 3, dt);
      cam.lookAt(0, Math.max(0.8, sh[1] * 0.5), sh[2] * 0.85);
      if (i >= buf.length - 1) { R.t = 0; R.i = 0; Object.keys(this.athletes).forEach(function (k) { self.athletes[k].resetFeet(); }); }
    },

    // ============================================================ results
    onMatchOver: function () {
      var self = this;
      setTimeout(function () { self.finishMatch(false); }, 2600);
    },

    finishMatch: function (forfeit) {
      var m = this.match; if (!m || this.state === 'result') return;
      var me = m.byId(this.localId);
      var win = !forfeit && m.rules.winner === me.side;
      var sum = m.summary();
      var cfg = this.matchCfg;
      var verified = this.net ? !this.net.disputed : true;
      var opp = m.players.filter(function (p) { return p.side !== me.side; });
      var oppLevel = opp[0] && opp[0].level != null ? opp[0].level : 2;
      var rec = UI.recordMatch({
        win: win, ranked: !!(cfg.online && cfg.ranked), verified: verified, mode: cfg.mode, oppLevel: oppLevel, vs: opp.map(function (p) { return p.name; }).join(' & '),
        format: m.rules.format.label, games: sum.games.map(function (g) { return g[me.side] + '-' + g[1 - me.side]; }).join(', ') || (forfeit ? 'Forfeit' : '-'),
        rallies: sum.rallies, longestRally: sum.longestRally, maxSmash: me.stats.maxSmash, perfect: me.stats.perfect, tournamentWin: win && cfg.mode === 'tournament'
      });
      // career progression
      var careerMsgs = [];
      if (cfg.career && win) {
        var ev = UI.CAREER[cfg.career.si].events[cfg.career.ei];
        if (ev.t === 'cup' && cfg.career.round < ev.lv.length - 1) { this.nextCupRound = { si: cfg.career.si, ei: cfg.career.ei, round: cfg.career.round + 1 }; careerMsgs.push('Through to round ' + (cfg.career.round + 2) + '!'); }
        else { careerMsgs = careerMsgs.concat(UI.completeCareerEvent(cfg.career.si, cfg.career.ei)); careerMsgs.unshift('Event complete'); }
      } else this.nextCupRound = null;
      // report to the FynPlay host (coins / tournament settlement / leaderboard)
      var score = win ? 200 + sum.rallies * 2 : 50 + sum.rallies;
      Host.call('onMatchFinished', JSON.stringify({
        outcome: win ? 'WIN' : 'LOSS', score: score, mode: cfg.mode, vsBot: !cfg.online, verified: verified, ranked: !!cfg.ranked, forfeit: !!forfeit,
        games: sum.games, format: m.rules.format.id, discipline: m.discipline, durationSec: sum.durationSec, botLevel: oppLevel
      }));
      // result screen
      this.state = 'result';
      $('hud').classList.add('hidden'); $('break-card').classList.add('hidden');
      var badge = $('res-badge'); badge.textContent = win ? UI.t('victory') : UI.t('defeat'); badge.classList.toggle('loss', !win);
      $('res-title').textContent = m.sidePlayers(me.side).map(function (p) { return p.name; }).join(' & ') + '  vs  ' + opp.map(function (p) { return p.name; }).join(' & ');
      $('res-games').innerHTML = sum.games.map(function (g) { return '<div>' + g[me.side] + ' – ' + g[1 - me.side] + '</div>'; }).join('') || '<div>' + (forfeit ? 'Forfeit' : '—') + '</div>';
      var mine = me.stats, theirs = opp[0] ? opp[0].stats : {};
      var rows = [['Duration', Math.floor(sum.durationSec / 60) + 'm ' + (sum.durationSec % 60) + 's', ''], ['Winners', mine.winners, theirs.winners], ['Errors', mine.errors, theirs.errors],
        ['Smashes', mine.smashes, theirs.smashes], ['Fastest smash', (mine.maxSmash || 0) + ' km/h', (theirs.maxSmash || 0) + ' km/h'], ['Perfect contacts', mine.perfect, theirs.perfect],
        ['Longest rally', sum.longestRally + ' shots', '']];
      $('res-stats').innerHTML = '<span class="h"></span><span class="h">YOU</span><span class="h">OPP</span>' + rows.map(function (r) { return '<span>' + r[0] + '</span><b>' + r[1] + '</b><span>' + r[2] + '</span>'; }).join('');
      var rw = ['+' + rec.xp + ' XP'];
      if (rec.rp) rw.push((rec.rp > 0 ? '+' : '') + rec.rp + ' Rank Pts');
      if (!verified) rw.push('⚠ Result unverified — not ranked/settled');
      rw = rw.concat(careerMsgs);
      $('res-rewards').innerHTML = rw.map(function (t) { return '<span>' + UI.esc(t) + '</span>'; }).join('');
      $('res-rematch').textContent = this.nextCupRound ? 'Next round ▶' : UI.t('rematch');
      $('res-rematch').classList.toggle('hidden', !!cfg.online || cfg.mode === 'tournament');
      $('result').classList.remove('hidden');
      this.audio.ui(win ? 'reward' : 'error');
      this.camT = 0;
    },

    rematch: function () {
      $('result').classList.add('hidden');
      if (this.nextCupRound) { var n = this.nextCupRound; this.nextCupRound = null; this.startCareerEvent(n.si, n.ei, n.round); return; }
      var c = Object.assign({}, this.matchCfg); delete c.players;
      this.startMatch(c);
    },

    // ============================================================ career
    startCareerEvent: function (si, ei, round) {
      var ev = UI.CAREER[si].events[ei];
      var s = Store.data.settings;
      if (ev.t === 'skill') { this.startPractice(ev.drill, { career: { si: si, ei: ei, goal: ev.goal } }); return; }
      var lv = ev.t === 'cup' ? ev.lv[round || 0] : ev.lv;
      var stadium = ['academy', 'complex', 'arena', 'night', 'arena', 'championship', 'championship'][si] || 'arena';
      if (!UI.stadiumUnlocked(stadium)) stadium = 'arena';
      this.startMatch({ mode: 'career', discipline: 'singles', format: ev.fmt, stadium: stadium, surface: si >= 5 ? 'tournament' : s.surface, level: lv, career: { si: si, ei: ei, round: round || 0 } });
    },

    // ============================================================ practice
    startPractice: function (id, extra) {
      extra = extra || {};
      var s = Store.data.settings;
      var me = Object.assign({}, Store.data.appearance, { name: this.hostInfo.name || 'YOU' });
      var coach = this.makeOpponent(3);
      var m = this.startMatch({ mode: 'practice', discipline: 'singles', format: 'QUICK_11', stadium: UI.stadiumUnlocked('academy') ? 'academy' : 'arena', surface: 'wood', level: 2,
        practice: { id: id }, players: [{ id: 0, side: 0, kind: 'human', name: me.name, appearance: me }, { id: 1, side: 1, kind: 'ai', level: 3, name: 'Coach ' + coach.name.split(' ')[0], appearance: coach.app }] });
      m.byId(1).puppet = true;
      this.practice = new Drill(this, id, extra.career || null);
      m.onPracticeLand = this.practice.onLand.bind(this.practice);
    },

    // ============================================================ online
    startOnline: function (room) {
      // room: {roomCode, localUid, hostUid, memberUids, names, discipline, format, status, statePayload, moveCount, entryFee, ranked}
      var discipline = room.discipline === 'doubles' ? 'doubles' : 'singles';
      var need = discipline === 'doubles' ? 4 : 2;
      this.pendingRoom = room;
      if ((room.memberUids || []).length < need || room.status === 'WAITING') {
        this.showWaitingRoom(room, need);
        return;
      }
      UI.closeModal();
      this.net = new root.BMNet(this);
      room.discipline = discipline;
      this.net.attach(room);
      var players = this.net.playersConfig();
      var self = this;
      var me = Object.assign({}, Store.data.appearance, { name: this.hostInfo.name || 'YOU' });
      players.forEach(function (p, i) { p.appearance = p.kind === 'human' ? me : self.makeOpponent(i * 7 + 1).app; if (p.kind !== 'human') p.appearance.name = p.name; });
      var fmt = C.FORMATS[room.format] ? room.format : C.formatForDate(Date.now());
      this.startMatch({ mode: room.entryFee > 0 ? 'tournament' : 'online', online: true, ranked: room.ranked !== false, discipline: discipline, format: fmt, stadium: room.stadium || 'championship',
        surface: room.surface || 'tournament', players: players, localId: this.net.localIndex, firstServer: 0 });
      if (!this.net.resumeFrom(room.statePayload) && this.net.isHost) this.net.send({ k: 'start' }, room.hostUid, false, '', 'Match started');
    },
    showWaitingRoom: function (room, need) {
      var body = UI.openModal('🏸 Room ' + room.roomCode, { narrow: true });
      body.innerHTML = '<p class="muted">Share this code with your friends: <b style="font-size:22px;letter-spacing:4px;color:#f5c76a">' + UI.esc(room.roomCode) + '</b></p>' +
        '<div class="list">' + Array.apply(null, Array(need)).map(function (_, i) { var n = (room.names || [])[i]; return '<div class="row"><span class="tag' + (n ? '' : ' loss') + '">' + (n ? 'READY' : 'WAITING') + '</span><span class="grow">' + UI.esc(n || 'Open seat') + '</span><span class="muted">' + (i % 2 === 0 || need === 2 && i === 0 ? 'Team A' : 'Team B') + '</span></div>'; }).join('') + '</div>' +
        '<p class="muted">The match starts automatically when all ' + need + ' players have joined.</p>';
      UI.foot([{ label: 'Invite friends', onClick: function () { Host.call('inviteFriends', room.roomCode); } }, { label: 'Leave room', cls: 'danger', onClick: function () { UI.closeModal(); Host.call('leaveOnlineRoom'); } }]);
    },
    onRoomUpdate: function (u) {
      if (!this.net) { if (this.pendingRoom && u) { var r = Object.assign(this.pendingRoom, u); this.startOnline(r); } return; }
      this.net.onRoomUpdate(u);
      if (u.status === 'FINISHED' && this.match && !this.match.rules.matchOver && this.state === 'match') {
        // opponent forfeited / left
        var me = this.match.byId(this.localId);
        if (u.winnerUid && u.winnerUid === this.hostInfo.uid) { this.notify('WIN', 'Opponent left the match', 'win'); this.match.rules.matchOver = true; this.match.rules.winner = me.side; this.finishMatch(false); }
      }
    },
    onRemoteHit: function () { },
    onNetResync: function () { this.updateScorebug(true); },
    onNetDispute: function (why) { console.warn('dispute', why); this.flashHint('⚠ Sync check failed — result will be unverified', 2500); }
  };

  // ================================================================ Drills
  function Drill(game, id, career) {
    this.g = game; this.id = id; this.career = career;
    this.count = 0; this.score = 0; this.total = { serve: 10, smash: 12, drop: 12, net: 12, clear: 12, footwork: 12, defense: 12, accuracy: 12, reaction: 15 }[id] || 12;
    this.nextAt = 1.2; this.state = 'wait'; this.targets = []; this.t = 0;
    this.rand = C.rng(Date.now() & 0xffff);
    var m = game.match;
    m.practice = { id: id };
    if (id === 'serve') { m.rules.server = 0; }
    this.buildTargets();
    game.practiceHidesMarker = id === 'accuracy';
    game.hint(UI.DRILLS.filter(function (d) { return d.id === id; })[0].desc);
    $('sb-name-1').textContent = 'DRILL';
    this.updateBug();
  }
  Drill.prototype.updateBug = function () {
    $('sb-name-0').textContent = '★ ' + UI.DRILLS.filter(function (d) { return d.id === this.id; }, this)[0].name;
    $('sb-score-0').textContent = Math.round(this.score);
    $('sb-name-1').textContent = 'Shots';
    $('sb-score-1').textContent = this.count + '/' + this.total;
    $('sb-games-0').textContent = ''; $('sb-games-1').textContent = '';
    if (this.career) $('sb-game').textContent = 'Goal ' + this.career.goal;
  };
  Drill.prototype.mkTarget = function (x, z, r, color) {
    var mesh = new THREE.Mesh(new THREE.RingGeometry(r * 0.7, r, 36), new THREE.MeshBasicMaterial({ color: color || 0xf5c76a, transparent: true, opacity: 0.85, depthWrite: false }));
    mesh.rotation.x = -Math.PI / 2; mesh.position.set(x, 0.015, z);
    var fill = new THREE.Mesh(new THREE.CircleGeometry(r * 0.7, 36), new THREE.MeshBasicMaterial({ color: color || 0xf5c76a, transparent: true, opacity: 0.22, depthWrite: false }));
    fill.rotation.x = -Math.PI / 2; fill.position.set(x, 0.014, z);
    this.g.scene.add(mesh, fill);
    var t = { x: x, z: z, r: r, mesh: mesh, fill: fill };
    this.targets.push(t); return t;
  };
  Drill.prototype.clearTargets = function () { var sc = this.g.scene; this.targets.forEach(function (t) { sc.remove(t.mesh, t.fill); t.mesh.geometry.dispose(); t.fill.geometry.dispose(); }); this.targets = []; };
  Drill.prototype.buildTargets = function () {
    this.clearTargets();
    var id = this.id;
    if (id === 'serve') { this.mkTarget(-0.6, -2.4, 0.45, 0x38bdf8); this.mkTarget(-2.2, -6.3, 0.5, 0xf5c76a); this.mkTarget(-0.3, -6.3, 0.5, 0xf5c76a); }
    else if (id === 'drop') this.mkTarget(0, -1.3, 1.0, 0x38bdf8);
    else if (id === 'net') this.mkTarget(0, -0.7, 0.8, 0x38bdf8);
    else if (id === 'clear') this.mkTarget(0, -6.0, 1.1, 0xf5c76a);
    else if (id === 'smash') { this.mkTarget(-2.0, -4.5, 0.8, 0xef4444); this.mkTarget(2.0, -4.5, 0.8, 0xef4444); }
    else if (id === 'accuracy') this.newAccuracyTarget();
    else if (id === 'footwork') this.newCorner();
  };
  Drill.prototype.newAccuracyTarget = function () {
    this.clearTargets();
    this.mkTarget((this.rand() * 2 - 1) * 2.2, -(1.2 + this.rand() * 5), 0.7, 0x22c55e);
  };
  Drill.prototype.newCorner = function () {
    this.clearTargets();
    var corners = [[-2.2, 1.0], [2.2, 1.0], [-2.3, 3.6], [2.3, 3.6], [-2.2, 6.0], [2.2, 6.0]];
    var c = corners[Math.floor(this.rand() * corners.length)];
    if (this.last && this.last[0] === c[0] && this.last[1] === c[1]) c = corners[(corners.indexOf(c) + 2) % corners.length];
    this.last = c; this.cornerAt = this.t;
    this.mkTarget(c[0], c[1], 0.45, 0x22c55e);
  };
  Drill.prototype.update = function (dt) {
    var m = this.g.match; this.t += dt;
    if (this.state === 'done') return;
    var feeder = m.byId(1);
    if (this.id === 'footwork') {
      if (m.phase !== 'intro' && m.phase !== 'rally') { m.phase = 'rally'; m.byId(0).locked = false; }
      var me = m.byId(0), t = this.targets[0];
      if (t && Math.hypot(me.x - t.x, me.z - t.z) < 0.55) {
        var dtc = this.t - this.cornerAt; this.score += Math.max(10, Math.round(140 - dtc * 45)); this.count++;
        this.g.audio.ui('confirm'); this.updateBug();
        if (this.count >= this.total) return this.finish();
        this.newCorner();
      }
      feeder.aiMove = { x: 0, z: -3.5 };
      return;
    }
    if (this.id === 'serve') {
      if (this.serveResetAt && this.t >= this.serveResetAt) {
        this.serveResetAt = 0;
        m.flight = null; m.phase = 'preServe'; m.placeForServe(); m.emit({ type: 'serveReady' });
      }
      return;
    }
    feeder.aiMove = { x: 0, z: -4.2 };
    if (m.phase === 'intro') return;
    if (m.phase === 'preServe' || m.phase === 'serving') { m.phase = 'rally'; m.byId(0).locked = false; m.byId(0).swing = null; this.g.hint(''); }
    if (this.state === 'wait' && this.t >= this.nextAt && (!m.flight || m.flight.done)) this.feed();
  };
  Drill.prototype.feed = function () {
    var m = this.g.match, f = m.byId(1), me = m.byId(0);
    var shot, tx, tz, from = [f.x - 0.3, 1.0, f.z + 0.4];
    var r = this.rand;
    switch (this.id) {
      case 'smash': shot = 'LIFT'; tx = (r() * 2 - 1) * 1.6; tz = 4.6 + r() * 1.2; from = [f.x, 0.8, -1.6]; break;
      case 'drop': case 'clear': shot = 'CLEAR'; tx = (r() * 2 - 1) * 1.8; tz = 5.0 + r() * 1.0; from = [f.x, 2.4, -4.5]; break;
      case 'net': shot = 'NET_SHOT'; tx = (r() * 2 - 1) * 1.6; tz = 0.6 + r() * 0.5; from = [(r() * 2 - 1) * 1.2, 0.9, -0.9]; break;
      case 'defense': shot = 'SMASH'; tx = me.x + (r() * 2 - 1) * 1.4; tz = 3.2 + r() * 1.8; from = [(r() * 2 - 1) * 1.5, 2.6, -4.2]; break;
      case 'accuracy': { var opts = ['CLEAR', 'LIFT', 'NET_SHOT', 'DRIVE']; shot = opts[Math.floor(r() * opts.length)]; tx = (r() * 2 - 1) * 1.8; tz = shot === 'NET_SHOT' ? 1.0 : 3 + r() * 2.5; from = [f.x, shot === 'NET_SHOT' ? 0.9 : 1.6, shot === 'NET_SHOT' ? -1.0 : -3.6]; break; }
      case 'reaction': shot = 'DRIVE'; tx = me.x + (r() * 2 - 1) * 0.9; tz = me.z + (r() * 2 - 1) * 0.6; from = [(r() * 2 - 1) * 1.2, 1.4, -2.6]; break;
      default: shot = 'CLEAR'; tx = 0; tz = 5.5;
    }
    f.x = from[0]; f.z = from[2] - 0.35;
    var sol = C.solveShot(shot, from, clamp(tx, -2.4, 2.4), clamp(tz, 0.4, 6.4), this.id === 'reaction' ? 0.85 : (this.id === 'defense' ? 0.75 : 1), { assistClearance: true });
    m.phase = 'rally'; m.rallyHits = 0;
    m.startFlight(from, sol.v0, 1, 1, shot, false, null, 0);
    // feeder animation
    f.swing = { family: from[1] > 1.9 ? 'over' : (from[1] < 1.0 ? 'under' : 'side'), hand: 'fore', start: m.time - 0.25, contactTime: m.time, end: m.time + 0.4, done: true, plan: null, contactWorld: from };
    this.g.audio.hit(shot, 0.8, 0);
    this.state = 'live';
  };
  Drill.prototype.onPlayerHit = function (e) { this.lastHit = e; };
  Drill.prototype.onServeReady = function () { };
  Drill.prototype.onLand = function (f, adj) {
    var m = this.g.match, end = f.path.end;
    var pts = 0, msg = '';
    if (this.id === 'serve') {
      if (adj.reason === 'ACE') {
        var best = 0; this.targets.forEach(function (t) { var d = Math.hypot(end.x - t.x, end.z - t.z); best = Math.max(best, Math.max(0, 1 - d / 1.6)); });
        pts = 40 + Math.round(best * 60); msg = 'In! +' + pts;
      } else msg = adj.reason === 'SERVE_NET' ? 'Into the net' : 'Fault — out';
      this.count++;
      this.after(pts, msg);
      this.serveResetAt = this.t + 0.9;
      return;
    }
    if (f.side === 1) { // a feed landed on the player's side: missed
      this.count++; msg = 'Missed';
      if (this.id === 'reaction' || this.id === 'defense') msg = 'Too slow!';
      return this.after(0, msg);
    }
    var inCourt = C.isInCourt(end.x, end.z, 1, 'singles') && end.type === 'floor';
    var hit = this.lastHit || {};
    if (!inCourt) { msg = end.type === 'net' ? 'Net' : 'Out'; }
    else {
      switch (this.id) {
        case 'smash': pts = 40 + Math.round(clamp((hit.speedKmh || 0) - 150, 0, 200) / 4) + (this.targets.some(function (t) { return Math.hypot(end.x - t.x, end.z - t.z) < t.r; }) ? 25 : 0); break;
        case 'drop': pts = Math.round(100 * Math.max(0.2, 1 - Math.hypot(end.x, end.z + 1.3) / 2.2)); break;
        case 'net': pts = Math.abs(end.z) < 1.6 ? Math.round(100 * Math.max(0.3, 1 - Math.abs(end.z) / 2)) : 15; break;
        case 'clear': pts = Math.abs(end.z) > 5.2 ? 100 : Math.round(Math.abs(end.z) / 5.2 * 50); break;
        case 'defense': case 'reaction': pts = 100; break;
        case 'accuracy': { var t = this.targets[0]; var d = t ? Math.hypot(end.x - t.x, end.z - t.z) : 9; pts = Math.round(100 * Math.max(0, 1 - d / 2.2)); this.newAccuracyTarget(); break; }
      }
      msg = '+' + pts;
    }
    this.count++;
    this.after(pts, msg);
  };
  Drill.prototype.after = function (pts, msg) {
    this.score += pts; this.updateBug();
    this.g.notify(pts > 0 ? '+' + pts : msg, pts > 0 ? msg : '', pts >= 80 ? 'win' : (pts > 0 ? 'let' : 'out'));
    this.g.audio.ui(pts > 0 ? 'confirm' : 'error');
    if (this.count >= this.total) { this.finish(); return; }
    this.state = 'wait'; this.nextAt = this.t + (this.id === 'reaction' ? 0.6 : 1.1);
  };
  Drill.prototype.finish = function () {
    this.state = 'done';
    var g = this.g, sc = Math.round(this.score);
    UI.recordPractice(this.id, sc);
    var hist = Store.data.practice[this.id] || [];
    var prevBest = hist.length > 1 ? Math.max.apply(null, hist.slice(0, -1)) : 0;
    var msgs = [];
    if (this.career) {
      if (sc >= this.career.goal) msgs = ['Skill test passed!'].concat(UI.completeCareerEvent(this.career.si, this.career.ei));
      else msgs = ['Goal ' + this.career.goal + ' not reached — try again'];
    }
    this.clearTargets();
    g.state = 'result';
    $('hud').classList.add('hidden');
    $('res-badge').textContent = 'DRILL COMPLETE'; $('res-badge').classList.remove('loss');
    $('res-title').textContent = UI.DRILLS.filter(function (d) { return d.id === this.id; }, this)[0].name;
    $('res-games').innerHTML = '<div>' + sc + ' pts</div>';
    $('res-stats').innerHTML = '<span>Previous best</span><b>' + prevBest + '</b><span></span><span>Attempts</span><b>' + hist.length + '</b><span></span><span>Improvement</span><b>' + (prevBest ? (sc >= prevBest ? '+' : '') + (sc - prevBest) : 'first run') + '</b><span></span>';
    $('res-rewards').innerHTML = ['+' + Math.round(sc / 50) + ' XP'].concat(msgs).map(function (t) { return '<span>' + UI.esc(t) + '</span>'; }).join('');
    $('res-rematch').textContent = 'Try again'; $('res-rematch').classList.remove('hidden');
    $('result').classList.remove('hidden');
    var id = this.id, career = this.career;
    $('res-rematch').onclick = function () { $('result').classList.add('hidden'); g.startPractice(id, career ? { career: career } : {}); $('res-rematch').onclick = function () { g.rematch(); }; };
    g.audio.ui('reward');
  };

  // ================================================================ public API for the Android host
  root.BadmintonApp = {
    init: function (cfg) { G.hostInit(typeof cfg === 'string' ? JSON.parse(cfg) : cfg); },
    updateHost: function (u) { G.hostUpdate(typeof u === 'string' ? JSON.parse(u) : u); },
    onRoomUpdate: function (u) { G.onRoomUpdate(typeof u === 'string' ? JSON.parse(u) : u); },
    onSendAck: function (ms) { if (G.net) G.net.onSendAck(ms); },
    onQuickChat: function (who, text) { G.chat(who, text); },
    onBack: function () { G.hostBack(); },
    setSound: function (on) { G.audio.setEnabled(on); },
    _game: G
  };
  root.BMGame = G;
  window.addEventListener('load', function () { G.boot(); });
  document.addEventListener('visibilitychange', function () { if (document.hidden && G.state === 'match' && !G.net) G.setPaused(true); });
})(typeof self !== 'undefined' ? self : this);
