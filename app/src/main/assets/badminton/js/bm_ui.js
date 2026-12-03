/*
 * FinPlay Badminton Pro — lobby & menus, persistence (per user), progression, i18n,
 * settings and the custom HUD layout editor.
 */
(function (root) {
  'use strict';
  var A = root.BMAthlete, W = root.BMWorld, C = root.BMCore;

  // ------------------------------------------------------------ host bridge
  var Host = {
    has: function () { return !!root.AndroidBadminton; },
    call: function (fn) {
      var args = Array.prototype.slice.call(arguments, 1);
      try { if (root.AndroidBadminton && typeof root.AndroidBadminton[fn] === 'function') { root.AndroidBadminton[fn].apply(root.AndroidBadminton, args); return true; } } catch (e) { console.warn('host call failed', fn, e); }
      return false;
    }
  };

  // ------------------------------------------------------------ i18n
  var STR = {
    en: {
      rotate: 'Rotate your phone to landscape', played: 'Played', wins: 'Wins', losses: 'Losses', rp: 'Rank Pts', customize: 'Customize athlete',
      quick: 'Quick Play', quickSub: 'Auto matchmaking', online: 'Online Match', onlineSub: 'Ranked & unranked', friends: 'Play with Friends', friendsSub: 'Private room / code',
      ai: 'Play vs AI', aiSub: '5 difficulty levels', career: 'Career', careerSub: 'Beginner → Champion', tournament: 'Tournament', tournamentSub: 'Admin events',
      practice: 'Practice', practiceSub: '9 training drills', customize2: 'Customize', customizeSub: 'Athlete & outfit', shop: 'Racket Shop', shopSub: 'Cosmetic rackets',
      leaderboard: 'Leaderboard', leaderboardSub: 'Rankings & seasons', history: 'Match History', historySub: 'Recent results', settings: 'Settings', settingsSub: 'Controls, HUD, audio',
      paused: 'Paused', resume: 'Resume', replay: 'Replay last rally', editHud: 'Edit HUD', quit: 'Quit match', continue: 'Continue', rematch: 'Rematch', lobby: 'Back to lobby',
      swipeHint: 'Swipe: ↑ attack • ↓ soft • ←/→ placement', start: 'Start match', victory: 'VICTORY', defeat: 'DEFEAT', serve: 'Your serve — pick a serve',
      onlineOnly: 'Online play needs the FynPlay app (sign-in & rooms).'
    },
    bn: {
      rotate: 'ফোনটি ল্যান্ডস্কেপে ঘোরান', played: 'খেলা', wins: 'জয়', losses: 'হার', rp: 'র‍্যাংক পয়েন্ট', customize: 'অ্যাথলিট সাজান',
      quick: 'কুইক প্লে', quickSub: 'অটো ম্যাচমেকিং', online: 'অনলাইন ম্যাচ', onlineSub: 'র‍্যাংকড ও আনর‍্যাংকড', friends: 'বন্ধুদের সাথে', friendsSub: 'প্রাইভেট রুম / কোড',
      ai: 'AI এর সাথে', aiSub: '৫টি কঠিনতার স্তর', career: 'ক্যারিয়ার', careerSub: 'বিগিনার → চ্যাম্পিয়ন', tournament: 'টুর্নামেন্ট', tournamentSub: 'অ্যাডমিন ইভেন্ট',
      practice: 'প্র্যাকটিস', practiceSub: '৯টি ট্রেনিং ড্রিল', customize2: 'কাস্টমাইজ', customizeSub: 'অ্যাথলিট ও পোশাক', shop: 'র‍্যাকেট শপ', shopSub: 'কসমেটিক র‍্যাকেট',
      leaderboard: 'লিডারবোর্ড', leaderboardSub: 'র‍্যাংকিং ও সিজন', history: 'ম্যাচ হিস্ট্রি', historySub: 'সাম্প্রতিক ফল', settings: 'সেটিংস', settingsSub: 'কন্ট্রোল, HUD, অডিও',
      paused: 'বিরতি', resume: 'চালিয়ে যান', replay: 'শেষ র‍্যালি রিপ্লে', editHud: 'HUD এডিট', quit: 'ম্যাচ ছাড়ুন', continue: 'চালিয়ে যান', rematch: 'আবার খেলুন', lobby: 'লবিতে ফিরুন',
      swipeHint: 'সোয়াইপ: ↑ আক্রমণ • ↓ নরম • ←/→ দিক', start: 'ম্যাচ শুরু', victory: 'বিজয়', defeat: 'পরাজয়', serve: 'আপনার সার্ভ — সার্ভ বেছে নিন',
      onlineOnly: 'অনলাইন খেলার জন্য FynPlay অ্যাপ প্রয়োজন।'
    }
  };

  // ------------------------------------------------------------ persistence
  var RANKS = [[0, 'Bronze'], [200, 'Silver'], [500, 'Gold'], [900, 'Platinum'], [1400, 'Diamond'], [2100, 'Master'], [3000, 'Champion']];
  var CAREER = [
    { name: 'Beginner', events: [{ t: 'match', lv: 0, fmt: 'QUICK_11', label: 'First steps vs Beginner bot' }, { t: 'skill', drill: 'serve', goal: 600, label: 'Serving test (600 pts)' }, { t: 'match', lv: 0, fmt: 'QUICK_11', label: 'Club night friendly' }], reward: { stadium: 'complex', item: 'jersey:3' } },
    { name: 'Amateur', events: [{ t: 'match', lv: 1, fmt: 'QUICK_11', label: 'Amateur league match' }, { t: 'skill', drill: 'clear', goal: 700, label: 'Clear depth test (700 pts)' }, { t: 'cup', lv: [1, 1], fmt: 'QUICK_11', label: 'Local Cup (2 rounds)' }], reward: { stadium: 'night', item: 'racket:light' } },
    { name: 'Club Player', events: [{ t: 'match', lv: 1, fmt: 'LEGACY_21', games: 1, label: 'Club championship R1' }, { t: 'skill', drill: 'smash', goal: 800, label: 'Smash power test (800 pts)' }, { t: 'cup', lv: [1, 2], fmt: 'QUICK_11', label: 'Club Championship' }], reward: { item: 'hair:mohawk', item2: 'shoes:3' } },
    { name: 'Regional Player', events: [{ t: 'match', lv: 2, fmt: 'BWF_15', label: 'Regional qualifier' }, { t: 'skill', drill: 'defense', goal: 700, label: 'Defence test (700 pts)' }, { t: 'cup', lv: [2, 2], fmt: 'QUICK_11', label: 'Regional Open' }], reward: { stadium: 'championship', item: 'racket:speed' } },
    { name: 'National Player', events: [{ t: 'match', lv: 3, fmt: 'BWF_15', label: 'National ranking match' }, { t: 'skill', drill: 'accuracy', goal: 800, label: 'Accuracy test (800 pts)' }, { t: 'cup', lv: [2, 3], fmt: 'BWF_15', label: 'National Championship' }], reward: { item: 'racket:power', item2: 'jersey:6' } },
    { name: 'Professional', events: [{ t: 'match', lv: 3, fmt: 'BWF_15', label: 'World Tour debut' }, { t: 'skill', drill: 'reaction', goal: 900, label: 'Reaction test (900 pts)' }, { t: 'cup', lv: [3, 4], fmt: 'BWF_15', label: 'World Tour Super 500' }], reward: { item: 'racket:control', item2: 'accessory:necklace' } },
    { name: 'International Champion', events: [{ t: 'match', lv: 4, fmt: 'BWF_15', label: 'World Championship semi-final' }, { t: 'match', lv: 4, fmt: 'LEGACY_21', label: 'Legacy 3×21 exhibition vs Pro' }, { t: 'cup', lv: [4, 4], fmt: 'BWF_15', label: 'World Finals' }], reward: { item: 'shuttle:gold', item2: 'jersey:4' } }
  ];
  var LOCKED_ITEMS = { 'jersey:3': 1, 'jersey:6': 5, 'jersey:4': 7, 'racket:light': 2, 'racket:speed': 4, 'racket:power': 5, 'racket:control': 6, 'hair:mohawk': 3, 'shoes:3': 3, 'accessory:necklace': 6, 'shuttle:gold': 7 };
  var DRILLS = [
    { id: 'serve', name: 'Serving Practice', icon: '🎯', desc: '10 serves into the lit service-court targets' },
    { id: 'smash', name: 'Smash Practice', icon: '💥', desc: 'Feeder lifts — smash steep, fast and inside' },
    { id: 'drop', name: 'Drop Shot Practice', icon: '🪶', desc: 'Feeder clears — drop into the front box' },
    { id: 'net', name: 'Net Shot Practice', icon: '🕸️', desc: 'Tumble tight net shots close to the tape' },
    { id: 'clear', name: 'Clear Practice', icon: '🏹', desc: 'Clear deep into the rear box' },
    { id: 'footwork', name: 'Footwork Practice', icon: '👟', desc: 'Touch the glowing corners as fast as you can' },
    { id: 'defense', name: 'Defensive Practice', icon: '🛡️', desc: 'Return smashes back into the court' },
    { id: 'accuracy', name: 'Target Accuracy', icon: '🎯', desc: 'Hit the moving targets with any stroke' },
    { id: 'reaction', name: 'Reaction Training', icon: '⚡', desc: 'Fast drives at your body — survive the barrage' }
  ];

  function defaults() {
    return {
      v: 1,
      appearance: A.defaultAppearance(),
      shuttleTheme: 'classic',
      settings: { controls: 'buttons', assist: 1, camera: 'broadcast', camSens: 0.6, quality: 'auto', vol: { master: 0.9, sfx: 1, crowd: 0.55, ui: 0.7, voice: 0.8 },
        showLanding: true, timingRing: true, lang: 'en', hudProfile: 0, stadium: 'arena', surface: 'green', format: C.formatForDate(Date.now()), discipline: 'singles', difficulty: 2, flag: '🇧🇩' },
      stats: { played: 0, wins: 0, losses: 0, points: 0, xp: 0, level: 1, tournamentWins: 0, longestRally: 0, maxSmash: 0, perfect: 0 },
      history: [], practice: {}, career: { stage: 0, done: {}, trophies: [] }, unlocked: {}, hud: [null, null, null]
    };
  }

  var Store = {
    uid: 'local',
    key: function () { return 'bm_profile_' + this.uid; },
    load: function (uid) {
      this.uid = (uid || 'local').replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 64) || 'local';
      var d = defaults();
      try {
        var raw = root.localStorage && root.localStorage.getItem(this.key());
        if (raw) {
          var p = JSON.parse(raw);
          // shallow-deep merge keeps new fields after updates
          for (var k in d) if (p[k] !== undefined) d[k] = (typeof d[k] === 'object' && !Array.isArray(d[k])) ? Object.assign(d[k], p[k]) : p[k];
          d.settings.vol = Object.assign(defaults().settings.vol, (p.settings || {}).vol || {});
        }
      } catch (e) { console.warn('profile load failed', e); }
      this.data = d;
      return d;
    },
    save: function () { try { root.localStorage && root.localStorage.setItem(this.key(), JSON.stringify(this.data)); } catch (e) { } }
  };

  function rankFor(points) { var r = RANKS[0][1]; RANKS.forEach(function (x) { if (points >= x[0]) r = x[1]; }); return r; }
  function levelFor(xp) { return Math.floor(Math.sqrt(xp / 60)) + 1; }
  function xpProgress(xp) { var l = levelFor(xp); var a = 60 * (l - 1) * (l - 1), b = 60 * l * l; return (xp - a) / (b - a); }
  function isUnlocked(key) {
    var need = LOCKED_ITEMS[key];
    if (!need) return true;
    var d = Store.data;
    return !!(d.unlocked[key]) || d.career.stage >= need;
  }
  function stadiumUnlocked(id) { var need = W.STADIUMS[id].unlock; return Store.data.career.stage >= need || !!Store.data.unlocked['stadium:' + id]; }

  // ------------------------------------------------------------ DOM helpers
  function $(id) { return document.getElementById(id); }
  function el(tag, cls, html) { var e = document.createElement(tag); if (cls) e.className = cls; if (html != null) e.innerHTML = html; return e; }
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }

  var UI = {
    game: null, host: Host, store: Store, STR: STR, DRILLS: DRILLS, CAREER: CAREER, esc: esc,
    t: function (k) { var l = Store.data ? Store.data.settings.lang : 'en'; return (STR[l] && STR[l][k]) || STR.en[k] || k; },

    toast: function (msg, ms) {
      var t = $('toast'); t.textContent = msg; t.classList.add('show');
      clearTimeout(this._tt); this._tt = setTimeout(function () { t.classList.remove('show'); }, ms || 2200);
    },

    applyI18n: function () {
      var self = this;
      document.querySelectorAll('[data-i18n]').forEach(function (n) { n.textContent = self.t(n.getAttribute('data-i18n')); });
    },

    init: function (game) {
      this.game = game;
      var self = this;
      document.querySelectorAll('#mode-grid .tile').forEach(function (b) {
        b.addEventListener('click', function () { game.audio.resume(); game.audio.ui('click'); self.openMode(b.getAttribute('data-mode')); });
      });
      $('pill-settings').onclick = function () { game.audio.ui('click'); self.showSettings(); };
      $('pill-exit').onclick = function () { if (!Host.call('exitToArena')) self.toast('Exit is available inside the FynPlay app'); };
      $('pill-name').onclick = function () { if (!Host.call('requestNameChange')) self.toast('Name changes use your FynPlay profile'); };
      $('pill-lang').onclick = function () { var s = Store.data.settings; s.lang = s.lang === 'en' ? 'bn' : 'en'; Store.save(); self.applyI18n(); self.refreshLobby(); };
      $('btn-customize-quick').onclick = function () { self.showCustomize('character'); };
      $('modal-close').onclick = function () { self.closeModal(); };
      this.applyI18n();
    },

    // ---------------- lobby profile card
    refreshLobby: function () {
      var d = Store.data, h = this.game.hostInfo;
      var name = h.name || d.appearance.name || 'Player';
      $('lobby-name').textContent = name; $('pc-name').textContent = name;
      $('lobby-coins').textContent = Math.floor(h.coins || 0);
      var av = $('pc-avatar');
      if (h.photo) { av.style.backgroundImage = 'url("' + h.photo.replace(/"/g, '') + '")'; av.textContent = ''; } else av.textContent = name.charAt(0).toUpperCase();
      d.stats.level = levelFor(d.stats.xp);
      $('pc-level').textContent = d.stats.level;
      $('pc-rank').textContent = rankFor(d.stats.points) + ' • ' + CAREER[Math.min(d.career.stage, CAREER.length - 1)].name;
      $('pc-flag').textContent = d.settings.flag || '🏳️';
      $('pc-xp').style.width = Math.round(xpProgress(d.stats.xp) * 100) + '%';
      $('st-played').textContent = d.stats.played; $('st-wins').textContent = d.stats.wins; $('st-losses').textContent = d.stats.losses; $('st-points').textContent = d.stats.points;
      $('pc-trophies').innerHTML = d.career.trophies.map(function (t) { return '<span title="' + esc(t) + '">🏆</span>'; }).join('') || '<span class="muted">No trophies yet</span>';
      $('stage-label').textContent = W.STADIUMS[d.settings.stadium].name;
    },

    // ---------------- modal
    openModal: function (title, opts) {
      opts = opts || {};
      $('modal-title').textContent = title;
      var card = document.querySelector('.modal-card');
      card.className = 'modal-card' + (opts.narrow ? ' narrow' : '') + (opts.side ? ' side' : '');
      $('modal-body').innerHTML = ''; $('modal-foot').innerHTML = '';
      $('modal').classList.remove('hidden');
      $('modal').style.background = opts.side ? 'transparent' : '';
      $('modal').style.backdropFilter = opts.side ? 'none' : '';
      $('modal').style.webkitBackdropFilter = opts.side ? 'none' : '';
      this.modalOnClose = opts.onClose || null;
      return $('modal-body');
    },
    closeModal: function () {
      $('modal').classList.add('hidden');
      if (this.modalOnClose) { var f = this.modalOnClose; this.modalOnClose = null; f(); }
    },
    foot: function (buttons) {
      var f = $('modal-foot'); f.innerHTML = '';
      buttons.forEach(function (b) { var e = el('button', 'btn ' + (b.cls || ''), esc(b.label)); e.onclick = b.onClick; if (b.disabled) e.disabled = true; f.appendChild(e); });
    },
    seg: function (parent, label, options, value, onChange, lockFn) {
      var f = el('div', 'field'); f.appendChild(el('label', null, esc(label)));
      var s = el('div', 'seg');
      options.forEach(function (o) {
        var b = el('button', o[0] === value ? 'on' : '', esc(o[1]));
        var locked = lockFn && lockFn(o[0]);
        if (locked) { b.classList.add('locked'); b.innerHTML += ' 🔒'; }
        b.onclick = function () {
          if (locked) { UI.toast('Unlock this in Career mode'); return; }
          s.querySelectorAll('button').forEach(function (x) { x.classList.remove('on'); }); b.classList.add('on'); onChange(o[0]);
          UI.game.audio.ui('click');
        };
        s.appendChild(b);
      });
      f.appendChild(s); parent.appendChild(f); return f;
    },
    swatch: function (parent, label, colors, idx, onChange, lockFn) {
      var f = el('div', 'field'); f.appendChild(el('label', null, esc(label)));
      var s = el('div', 'swatches');
      colors.forEach(function (c, i) {
        var col = typeof c === 'string' ? c : (c.base || c.upper);
        var b = el('button', i === idx ? 'on' : '');
        if (col === 'none') { b.style.background = 'repeating-linear-gradient(45deg,#334155 0 4px,#1e293b 4px 8px)'; }
        else b.style.background = col;
        var locked = lockFn && lockFn(i);
        if (locked) { b.style.opacity = 0.35; b.title = 'Locked'; }
        b.onclick = function () { if (locked) { UI.toast('Unlock this in Career mode'); return; } s.querySelectorAll('button').forEach(function (x) { x.classList.remove('on'); }); b.classList.add('on'); onChange(i); UI.game.audio.ui('click'); };
        s.appendChild(b);
      });
      f.appendChild(s); parent.appendChild(f);
    },

    // ---------------- mode router
    openMode: function (mode) {
      var g = this.game;
      switch (mode) {
        case 'quick': return this.showQuick();
        case 'online': return this.showOnline();
        case 'friends': return this.showFriends();
        case 'ai': return this.showAISetup();
        case 'career': return this.showCareer();
        case 'tournament': return this.showTournament();
        case 'practice': return this.showPractice();
        case 'customize': return this.showCustomize('character');
        case 'shop': return this.showShop();
        case 'leaderboard': return this.showLeaderboard();
        case 'history': return this.showHistory();
        case 'settings': return this.showSettings();
      }
    },

    matchOptions: function (body, o, includeLevel) {
      var s = Store.data.settings;
      this.seg(body, 'Discipline', [['singles', 'Singles 1v1'], ['doubles', 'Doubles 2v2']], o.discipline, function (v) { o.discipline = v; });
      if (includeLevel) this.seg(body, 'AI difficulty', root.BMAI.LEVELS.map(function (l, i) { return [i, l.name]; }), o.difficulty, function (v) { o.difficulty = v; });
      this.seg(body, 'Scoring format', [['LEGACY_21', '3×21 Legacy'], ['BWF_15', '3×15 BWF (from 4 Jan 2027)'], ['QUICK_11', '1×11 Quick']], o.format, function (v) { o.format = v; });
      this.seg(body, 'Stadium', Object.keys(W.STADIUMS).map(function (k) { return [k, W.STADIUMS[k].name]; }), o.stadium, function (v) { o.stadium = v; UI.game.previewStadium(v, o.surface); }, function (k) { return !stadiumUnlocked(k); });
      this.seg(body, 'Court surface', Object.keys(W.SURFACES).map(function (k) { return [k, W.SURFACES[k].name]; }), o.surface, function (v) { o.surface = v; UI.game.previewStadium(o.stadium, v); });
    },

    showAISetup: function () {
      var s = Store.data.settings;
      var o = { discipline: s.discipline, difficulty: s.difficulty, format: s.format, stadium: stadiumUnlocked(s.stadium) ? s.stadium : 'arena', surface: s.surface };
      var body = this.openModal('🤖 ' + this.t('ai'), { side: true });
      this.matchOptions(body, o, true);
      body.appendChild(el('p', 'muted', 'Bots use the same physics, movement limits and timing system as you — higher levels react faster, position better and choose smarter shots.'));
      var self = this;
      this.foot([{ label: this.t('start') + ' ▶', cls: 'primary', onClick: function () {
        Object.assign(s, o); Store.save(); self.closeModal();
        self.game.startMatch({ mode: 'ai', discipline: o.discipline, format: o.format, stadium: o.stadium, surface: o.surface, level: o.difficulty });
      } }]);
    },

    showTournament: function () {
      var body = this.openModal('🎖️ ' + this.t('tournament'), { narrow: true });
      var self = this;
      body.appendChild(el('p', 'muted', 'Admin-configured badminton tournaments (knockout, league, round robin, groups) live in the FynPlay Tournament Hub. Entry fees and prizes are handled only by the FynPlay wallet backend. Competition rules: 3×21 until 3 Jan 2027, BWF 3×15 from 4 Jan 2027 unless the organiser sets otherwise.'));
      var a = el('button', 'btn primary', '🏆 Open badminton tournaments'); a.style.width = '100%'; a.style.marginBottom = '8px';
      a.onclick = function () { self.closeModal(); if (!Host.call('openTournamentLobby')) self.toast(self.t('onlineOnly')); };
      var b = el('button', 'btn', '🎟️ Entry-fee tier match vs AI'); b.style.width = '100%';
      b.onclick = function () { self.closeModal(); if (!Host.call('openTierLobby')) self.toast(self.t('onlineOnly')); };
      body.appendChild(a); body.appendChild(b);
    },

    showQuick: function () {
      var s = Store.data.settings;
      if (Host.has()) { Host.call('quickMatch', s.discipline, s.format); this.toast('Searching for an opponent…'); return; }
      this.toast(this.t('onlineOnly'));
    },

    showOnline: function () {
      var s = Store.data.settings;
      var o = { discipline: s.discipline, format: s.format, ranked: true };
      var body = this.openModal('🌐 ' + this.t('online'), { side: true });
      this.seg(body, 'Queue', [[true, 'Ranked'], [false, 'Unranked']], o.ranked, function (v) { o.ranked = v; });
      this.seg(body, 'Discipline', [['singles', 'Real-time 1v1'], ['doubles', 'Real-time 2v2']], o.discipline, function (v) { o.discipline = v; });
      this.seg(body, 'Scoring format', [['LEGACY_21', '3×21'], ['BWF_15', '3×15 BWF'], ['QUICK_11', '1×11 Quick']], o.format, function (v) { o.format = v; });
      body.appendChild(el('p', 'muted', 'Online rallies are verified shot-by-shot with the shared physics engine on every device. Ranked points only change from verified results.'));
      var self = this;
      this.foot([{ label: 'Find match', cls: 'primary', onClick: function () {
        s.discipline = o.discipline; s.format = o.format; Store.save(); self.closeModal();
        if (!Host.call('quickMatch', o.discipline, o.format)) self.toast(self.t('onlineOnly'));
      } }]);
    },

    showFriends: function () {
      var s = Store.data.settings;
      var o = { discipline: s.discipline, format: s.format, stadium: s.stadium, surface: s.surface };
      var body = this.openModal('👥 ' + this.t('friends'), { side: true });
      this.matchOptions(body, o, false);
      var f = el('div', 'field'); f.appendChild(el('label', null, 'Join by room code'));
      var inp = el('input'); inp.maxLength = 6; inp.placeholder = 'ABC123';
      inp.style.cssText = 'width:100%;padding:10px;border-radius:10px;border:1px solid rgba(148,163,184,.3);background:#0b1730;color:#fff;font-size:16px;letter-spacing:4px;text-transform:uppercase';
      f.appendChild(inp); body.appendChild(f);
      var self = this;
      this.foot([
        { label: 'Join room', onClick: function () { var code = inp.value.replace(/[^a-zA-Z0-9]/g, '').toUpperCase(); if (code.length !== 6) { self.toast('Enter the 6-character room code'); return; } self.closeModal(); if (!Host.call('joinRoom', code)) self.toast(self.t('onlineOnly')); } },
        { label: 'Create private room', cls: 'primary', onClick: function () { Object.assign(s, o); Store.save(); self.closeModal(); if (!Host.call('createPrivateRoom', o.discipline, o.format)) self.toast(self.t('onlineOnly')); } }
      ]);
    },

    // ---------------- practice
    showPractice: function () {
      var body = this.openModal('🎯 ' + this.t('practice'));
      var cards = el('div', 'cards');
      var self = this;
      DRILLS.forEach(function (d) {
        var scores = Store.data.practice[d.id] || [];
        var best = scores.length ? Math.max.apply(null, scores) : 0;
        var c = el('button', 'card', '<h4>' + d.icon + ' ' + esc(d.name) + '</h4><p>' + esc(d.desc) + '</p><div class="meta">Best ' + best + ' • Runs ' + scores.length + '</div>');
        if (scores.length > 1) c.appendChild(self.spark(scores.slice(-12)));
        c.onclick = function () { self.closeModal(); self.game.startPractice(d.id); };
        cards.appendChild(c);
      });
      body.appendChild(cards);
    },
    spark: function (vals) {
      var cv = document.createElement('canvas'); cv.className = 'spark'; cv.width = 200; cv.height = 36;
      var x = cv.getContext('2d'), mx = Math.max.apply(null, vals) || 1, mn = Math.min.apply(null, vals);
      x.strokeStyle = '#10b981'; x.lineWidth = 2; x.beginPath();
      vals.forEach(function (v, i) { var px = i / (vals.length - 1) * 196 + 2, py = 32 - (v - mn) / Math.max(1, mx - mn) * 28; if (i) x.lineTo(px, py); else x.moveTo(px, py); });
      x.stroke(); return cv;
    },

    // ---------------- career
    showCareer: function () {
      var body = this.openModal('🏆 ' + this.t('career'));
      var cr = Store.data.career, self = this;
      var head = el('p', 'muted', 'Stage ' + (cr.stage + 1) + ' / ' + CAREER.length + ' — ' + esc(CAREER[Math.min(cr.stage, CAREER.length - 1)].name) + '. Rewards are cosmetic and earned only by playing.');
      body.appendChild(head);
      var lad = el('div', 'ladder');
      CAREER.forEach(function (st, si) {
        var box = el('div', 'stage' + (si === cr.stage ? ' current' : '') + (si < cr.stage ? ' done' : ''));
        var rw = [st.reward.stadium ? 'Stadium: ' + W.STADIUMS[st.reward.stadium].name : null, st.reward.item, st.reward.item2].filter(Boolean).join(' • ');
        box.appendChild(el('h4', null, '<span>' + (si + 1) + '. ' + esc(st.name) + (si < cr.stage ? ' ✅' : '') + '</span><span class="muted">🎁 ' + esc(rw) + '</span>'));
        var evs = el('div', 'events');
        st.events.forEach(function (ev, ei) {
          var key = si + ':' + ei;
          var done = !!cr.done[key];
          var b = el('button', done ? 'done' : '', '<b>' + (done ? '✅ ' : '') + esc(ev.label) + '</b>' + (ev.t === 'match' ? 'vs ' + root.BMAI.LEVELS[ev.lv].name + ' • ' + C.FORMATS[ev.fmt].label : ev.t === 'cup' ? 'Knockout • ' + ev.lv.length + ' rounds' : 'Skill challenge'));
          if (si > cr.stage) b.disabled = true;
          b.onclick = function () { self.closeModal(); self.game.startCareerEvent(si, ei); };
          evs.appendChild(b);
        });
        box.appendChild(evs); lad.appendChild(box);
      });
      body.appendChild(lad);
      var ach = el('div', 'field'); ach.appendChild(el('label', null, 'Career statistics'));
      var s = Store.data.stats;
      ach.appendChild(el('p', 'muted', 'Matches ' + s.played + ' • Wins ' + s.wins + ' • Win% ' + (s.played ? Math.round(s.wins / s.played * 100) : 0) + ' • Longest rally ' + s.longestRally + ' • Fastest smash ' + s.maxSmash + ' km/h • Perfect contacts ' + s.perfect));
      body.appendChild(ach);
    },

    completeCareerEvent: function (si, ei) {
      var cr = Store.data.career;
      cr.done[si + ':' + ei] = true;
      var st = CAREER[si];
      var all = st.events.every(function (_, i) { return cr.done[si + ':' + i]; });
      var msgs = [];
      if (all && cr.stage === si && si < CAREER.length) {
        cr.stage = Math.min(CAREER.length, si + 1);
        cr.trophies.push(st.name + ' Champion');
        msgs.push('Promoted! ' + (CAREER[cr.stage] ? CAREER[cr.stage].name : 'Legend'));
        if (st.reward.stadium) { Store.data.unlocked['stadium:' + st.reward.stadium] = true; msgs.push('Unlocked ' + W.STADIUMS[st.reward.stadium].name); }
        [st.reward.item, st.reward.item2].forEach(function (it) { if (it) { Store.data.unlocked[it] = true; msgs.push('Unlocked ' + it.replace(':', ' ')); } });
      }
      Store.save();
      return msgs;
    },

    // ---------------- customize
    showCustomize: function (tab) {
      var self = this, ap = Store.data.appearance;
      var body = this.openModal('👕 ' + this.t('customize2'), { side: true, onClose: function () { Store.save(); self.game.refreshPreview(true); } });
      var tabs = el('div', 'tabs');
      [['character', 'Character'], ['outfit', 'Outfit'], ['gear', 'Accessories']].forEach(function (t) {
        var b = el('button', t[0] === tab ? 'on' : '', t[1]); b.onclick = function () { self.showCustomize(t[0]); }; tabs.appendChild(b);
      });
      body.appendChild(tabs);
      var upd = function () { Store.save(); self.game.refreshPreview(); };
      if (tab === 'character') {
        this.seg(body, 'Athlete', [['m', 'Male'], ['f', 'Female']], ap.gender, function (v) { ap.gender = v; if (v === 'f' && ap.hair === 'short') ap.hair = 'ponytail'; upd(); });
        this.seg(body, 'Body type', [['athletic', 'Athletic'], ['lean', 'Lean'], ['strong', 'Strong']], ap.body, function (v) { ap.body = v; upd(); });
        this.swatch(body, 'Skin tone', A.SKIN_TONES, ap.skin, function (i) { ap.skin = i; upd(); });
        this.seg(body, 'Face', [0, 1, 2, 3, 4, 5].map(function (i) { return [i, 'Face ' + (i + 1)]; }), ap.face, function (v) { ap.face = v; upd(); });
        this.seg(body, 'Hairstyle', A.HAIR_STYLES.map(function (h) { return [h, h.charAt(0).toUpperCase() + h.slice(1)]; }), ap.hair, function (v) { ap.hair = v; upd(); }, function (h) { return !isUnlocked('hair:' + h); });
        this.swatch(body, 'Hair colour', A.HAIR_COLORS, ap.hairColor, function (i) { ap.hairColor = i; upd(); });
        this.seg(body, 'Height', [[1.68, '1.68 m'], [1.74, '1.74 m'], [1.78, '1.78 m'], [1.84, '1.84 m'], [1.9, '1.90 m']], ap.height, function (v) { ap.height = v; upd(); });
      } else if (tab === 'outfit') {
        this.swatch(body, 'Jersey', A.JERSEYS, ap.jersey, function (i) { ap.jersey = i; upd(); }, function (i) { return !isUnlocked('jersey:' + i); });
        this.seg(body, 'Shirt number', [1, 3, 7, 9, 10, 11, 21, 88].map(function (n) { return [n, '#' + n]; }), ap.number, function (v) { ap.number = v; upd(); });
        this.swatch(body, 'Shorts', A.SHORTS, ap.shorts, function (i) { ap.shorts = i; upd(); });
        this.swatch(body, 'Shoes', A.SHOES, ap.shoes, function (i) { ap.shoes = i; upd(); }, function (i) { return !isUnlocked('shoes:' + i); });
        this.swatch(body, 'Socks', A.SOCKS, ap.socks, function (i) { ap.socks = i; upd(); });
        this.seg(body, 'Sock length', [[false, 'Ankle'], [true, 'Crew']], ap.socksLong, function (v) { ap.socksLong = v; upd(); });
      } else {
        this.swatch(body, 'Wristband', A.BANDS, ap.wristband, function (i) { ap.wristband = i; upd(); });
        this.swatch(body, 'Headband', A.BANDS, Math.max(0, A.BANDS.indexOf(ap.headband)), function (i) { ap.headband = A.BANDS[i]; upd(); });
        this.seg(body, 'Accessory', A.ACCESSORIES.map(function (a) { return [a, a.replace('_', ' ')]; }), ap.accessory, function (v) { ap.accessory = v; upd(); }, function (a) { return !isUnlocked('accessory:' + a); });
      }
    },

    // ---------------- shop (cosmetic)
    showShop: function () {
      var self = this, ap = Store.data.appearance;
      var body = this.openModal('🏸 ' + this.t('shop'), { side: true, onClose: function () { Store.save(); self.game.refreshPreview(true); } });
      body.appendChild(el('p', 'muted', 'Every racket plays identically — designs are purely cosmetic so matches stay fair. Unlock designs through Career.'));
      var cards = el('div', 'cards');
      Object.keys(W.RACKETS).forEach(function (k) {
        var r = W.RACKETS[k], locked = !isUnlocked('racket:' + k);
        var c = el('button', 'card' + (ap.racket === k ? ' on' : '') + (locked ? ' locked' : ''), '<h4>' + esc(r.name) + (locked ? ' 🔒' : '') + '</h4><p>' + esc(r.type) + ' look</p><div class="meta">' + (locked ? 'Career reward' : (ap.racket === k ? 'Equipped' : 'Equip')) + '</div>');
        c.onclick = function () { if (locked) { self.toast('Unlock in Career'); return; } ap.racket = k; ap.racketColors = null; Store.save(); self.game.refreshPreview(); self.showShop(); };
        cards.appendChild(c);
      });
      body.appendChild(cards);
      var hex = function (n) { return '#' + ('000000' + n.toString(16)).slice(-6); };
      var base = W.RACKETS[ap.racket] || W.RACKETS.carbon;
      var rc = ap.racketColors || {};
      var pal = ['#1b1f2a', '#f2f4f8', '#b71c1c', '#00a86b', '#283593', '#d4af37', '#f97316', '#7c3aed'];
      var setC = function (k, col) { ap.racketColors = Object.assign({}, ap.racketColors || {}); ap.racketColors[k] = parseInt(col.slice(1), 16); Store.save(); self.game.refreshPreview(); };
      [['frame', 'Frame'], ['string', 'String colour'], ['grip', 'Grip'], ['shaft', 'Shaft']].forEach(function (p) {
        var cur = hex(rc[p[0]] != null ? rc[p[0]] : base[p[0]]);
        var cols = [cur].concat(pal.filter(function (c) { return c !== cur; }));
        self.swatch(body, p[1], cols, 0, function (i) { setC(p[0], cols[i]); });
      });
      this.seg(body, 'Shuttle theme (unranked only)', Object.keys(W.SHUTTLE_THEMES).map(function (k) { return [k, W.SHUTTLE_THEMES[k].name]; }), Store.data.shuttleTheme, function (v) { Store.data.shuttleTheme = v; Store.save(); }, function (k) { return !isUnlocked('shuttle:' + k); });
    },

    // ---------------- leaderboard
    showLeaderboard: function () {
      var body = this.openModal('📊 ' + this.t('leaderboard'));
      var tabs = el('div', 'tabs'); var self = this;
      var cur = this._lbTab || 'global';
      [['global', 'Global'], ['friends', 'Friends'], ['country', 'Country'], ['weekly', 'Weekly'], ['monthly', 'Monthly'], ['season', 'Seasonal']].forEach(function (t) {
        var b = el('button', t[0] === cur ? 'on' : '', t[1]); b.onclick = function () { self._lbTab = t[0]; self.showLeaderboard(); }; tabs.appendChild(b);
      });
      body.appendChild(tabs);
      var hist = Store.data.history;
      var now = Date.now();
      var windowMs = { weekly: 7 * 864e5, monthly: 30 * 864e5, season: 91 * 864e5 }[cur];
      if (cur === 'global' || cur === 'friends' || cur === 'country') {
        var p = el('p', 'muted', cur === 'global' ? 'Global rankings use verified results from the FynPlay Arena leaderboard (cloud).' : (cur === 'friends' ? 'Friends rankings come from your FynPlay friends list in the Arena.' : 'Country rankings group players by the flag set in Settings.'));
        body.appendChild(p);
        var btn = el('button', 'btn primary', 'Open FynPlay Arena leaderboard');
        btn.onclick = function () { if (!Host.call('openLeaderboard')) self.toast(self.t('onlineOnly')); };
        body.appendChild(btn);
      }
      var list = el('div', 'list'); list.style.marginTop = '10px';
      var f = hist.filter(function (h) { return !windowMs || now - h.at < windowMs; });
      var w = f.filter(function (h) { return h.win; }).length;
      var pts = f.reduce(function (a, h) { return a + (h.rp || 0); }, 0);
      list.appendChild(el('div', 'row', '<span class="grow"><b>You</b> • ' + esc(rankFor(Store.data.stats.points)) + '</span><span>' + f.length + ' played</span><span>' + w + ' W</span><span>' + (f.length ? Math.round(w / f.length * 100) : 0) + '%</span><span class="tag">' + (windowMs ? pts : Store.data.stats.points) + ' RP</span>'));
      body.appendChild(list);
    },

    showHistory: function () {
      var body = this.openModal('🕑 ' + this.t('history'));
      var hist = Store.data.history.slice().reverse();
      if (!hist.length) { body.appendChild(el('p', 'muted', 'No matches yet — play a match vs AI to get started.')); return; }
      var list = el('div', 'list');
      hist.slice(0, 60).forEach(function (h) {
        var d = new Date(h.at);
        list.appendChild(el('div', 'row', '<span class="tag' + (h.win ? '' : ' loss') + '">' + (h.win ? 'WIN' : 'LOSS') + '</span><span class="grow">' + esc(h.vs) + ' <span class="muted">• ' + esc(h.mode) + ' • ' + esc(h.format) + (h.verified === false ? ' • unverified' : '') + '</span></span><span>' + esc(h.games) + '</span><span class="muted">' + d.toLocaleDateString() + '</span>'));
      });
      body.appendChild(list);
    },

    // ---------------- settings
    showSettings: function (inMatch) {
      var self = this, s = Store.data.settings, g = this.game;
      var body = this.openModal('⚙️ ' + this.t('settings'), { side: true, onClose: function () { Store.save(); g.applySettings(); if (inMatch) g.setPaused(true); } });
      this.seg(body, 'Control system', [['buttons', 'Buttons'], ['gestures', 'Advanced gestures']], s.controls, function (v) { s.controls = v; g.applySettings(); });
      this.seg(body, 'Footwork assist', [[0, 'Off (pro)'], [1, 'Low'], [2, 'High']], s.assist, function (v) { s.assist = v; g.applySettings(); });
      this.seg(body, 'Timing ring', [[true, 'Show'], [false, 'Hide']], s.timingRing, function (v) { s.timingRing = v; });
      this.seg(body, 'Landing marker', [[true, 'Show'], [false, 'Hide']], s.showLanding, function (v) { s.showLanding = v; });
      this.seg(body, 'Camera', [['broadcast', 'Broadcast'], ['dynamic', 'Dynamic follow'], ['high', 'High tactical']], s.camera, function (v) { s.camera = v; });
      var sl = function (label, get, set, min, max, step) {
        var r = el('div', 'slider-row'); r.appendChild(el('span', null, esc(label)));
        var i = el('input'); i.type = 'range'; i.min = min; i.max = max; i.step = step; i.value = get();
        i.oninput = function () { set(parseFloat(i.value)); g.applySettings(); };
        r.appendChild(i); body.appendChild(r);
      };
      sl('Camera sensitivity', function () { return s.camSens; }, function (v) { s.camSens = v; }, 0.1, 1, 0.05);
      this.seg(body, 'Graphics quality', [['auto', 'Auto'], ['low', 'Low'], ['med', 'Medium'], ['high', 'High']], s.quality, function (v) { s.quality = v; self.toast('Applies to the next match / stadium'); });
      var vf = el('div', 'field'); vf.appendChild(el('label', null, 'Audio')); body.appendChild(vf);
      [['master', 'Master'], ['sfx', 'Racket & court'], ['crowd', 'Crowd'], ['ui', 'Menu'], ['voice', 'Umpire voice']].forEach(function (k) {
        sl(k[1], function () { return s.vol[k[0]]; }, function (v) { s.vol[k[0]] = v; }, 0, 1, 0.05);
      });
      this.seg(body, 'Flag', [['🇧🇩', '🇧🇩'], ['🇮🇳', '🇮🇳'], ['🇵🇰', '🇵🇰'], ['🇲🇾', '🇲🇾'], ['🇮🇩', '🇮🇩'], ['🇨🇳', '🇨🇳'], ['🇯🇵', '🇯🇵'], ['🇩🇰', '🇩🇰'], ['🏳️', '🏳️']], s.flag, function (v) { s.flag = v; });
      this.seg(body, 'Language', [['en', 'English'], ['bn', 'বাংলা']], s.lang, function (v) { s.lang = v; self.applyI18n(); });
      this.foot([{ label: 'Edit HUD layout', onClick: function () { self.closeModal(); g.openHudEditor(); } }, { label: 'Done', cls: 'primary', onClick: function () { self.closeModal(); } }]);
    },

    // ---------------- results bookkeeping
    recordMatch: function (r) {
      var d = Store.data, st = d.stats;
      st.played++; if (r.win) st.wins++; else st.losses++;
      var rp = 0;
      if (r.ranked && r.verified) rp = r.win ? 25 + (r.oppLevel || 2) * 3 : -12;
      if (!r.ranked && r.mode === 'ai') rp = r.win ? 4 + r.oppLevel * 2 : 0;
      st.points = Math.max(0, st.points + rp);
      var xp = 20 + (r.win ? 30 : 10) + Math.min(40, r.rallies || 0);
      st.xp += xp;
      st.longestRally = Math.max(st.longestRally, r.longestRally || 0);
      st.maxSmash = Math.max(st.maxSmash, r.maxSmash || 0);
      st.perfect += r.perfect || 0;
      if (r.tournamentWin) st.tournamentWins++;
      d.history.push({ at: Date.now(), win: r.win, vs: r.vs, mode: r.mode, format: r.format, games: r.games, rp: rp, verified: r.verified });
      if (d.history.length > 200) d.history.splice(0, d.history.length - 200);
      Store.save();
      return { rp: rp, xp: xp };
    },
    recordPractice: function (id, score) {
      var p = Store.data.practice; (p[id] = p[id] || []).push(score); if (p[id].length > 50) p[id].shift();
      Store.data.stats.xp += Math.round(score / 50);
      Store.save();
    }
  };

  // ------------------------------------------------------------ HUD layout & editor
  var DEFAULT_HUD = {
    'joystick': { x: 0.12, y: 0.72, s: 1, o: 0.85, h: false },
    'btn-smash': { x: 0.905, y: 0.47, s: 1, o: 0.95, h: false },
    'btn-clear': { x: 0.815, y: 0.6, s: 1, o: 0.95, h: false },
    'btn-drop': { x: 0.91, y: 0.74, s: 1, o: 0.95, h: false },
    'btn-net': { x: 0.81, y: 0.86, s: 0.95, o: 0.95, h: false },
    'btn-drive': { x: 0.715, y: 0.76, s: 0.92, o: 0.95, h: false },
    'btn-special': { x: 0.775, y: 0.39, s: 0.85, o: 0.95, h: false }
  };
  var Hud = {
    layout: null, sel: null,
    load: function () {
      var d = Store.data, p = d.settings.hudProfile || 0;
      var saved = d.hud[p];
      this.layout = JSON.parse(JSON.stringify(DEFAULT_HUD));
      if (saved) for (var k in saved) this.layout[k] = Object.assign(this.layout[k] || {}, saved[k]);
      this.apply();
    },
    apply: function () {
      var Wd = window.innerWidth, Hd = window.innerHeight, L = this.layout;
      document.querySelectorAll('.hud-ctl').forEach(function (n) {
        var id = n.getAttribute('data-ctl'), c = L[id]; if (!c) return;
        var bw = n.offsetWidth || 76, bh = n.offsetHeight || 76;
        var half = Math.max(bw, bh) * c.s / 2;
        var cx = Math.max(half, Math.min(Wd - half, c.x * Wd)), cy = Math.max(half, Math.min(Hd - half, c.y * Hd));
        n.style.left = (cx - bw / 2) + 'px'; n.style.top = (cy - bh / 2) + 'px'; n.style.right = 'auto'; n.style.bottom = 'auto';
        n.style.transform = 'scale(' + c.s + ')'; n.style.opacity = c.o;
        n.classList.toggle('ghost', !!c.h);
        n.style.display = c.h && !document.body.classList.contains('editing') ? 'none' : '';
      });
    },
    save: function () { var d = Store.data; d.hud[d.settings.hudProfile || 0] = JSON.parse(JSON.stringify(this.layout)); Store.save(); UI.toast('HUD profile saved'); },
    open: function (onDone) {
      var self = this;
      document.body.classList.add('editing');
      $('hud').classList.remove('hidden'); $('hud-editor').classList.remove('hidden');
      $('gesture-zone').classList.add('hidden');
      $('he-profile').value = String(Store.data.settings.hudProfile || 0);
      this.apply();
      var drag = null;
      var nodes = document.querySelectorAll('.hud-ctl');
      var selNode = function (n) { nodes.forEach(function (x) { x.classList.remove('sel'); }); self.sel = n; if (n) { n.classList.add('sel'); var c = self.layout[n.getAttribute('data-ctl')]; $('he-size').value = c.s; $('he-opacity').value = c.o; $('he-hide').textContent = c.h ? 'Show' : 'Hide'; } };
      this._down = function (e) {
        var n = e.currentTarget; e.preventDefault(); e.stopPropagation(); selNode(n);
        drag = { n: n, id: n.getAttribute('data-ctl'), sx: e.clientX, sy: e.clientY, ox: self.layout[n.getAttribute('data-ctl')].x, oy: self.layout[n.getAttribute('data-ctl')].y };
      };
      this._move = function (e) {
        if (!drag) return;
        var c = self.layout[drag.id];
        c.x = Math.max(0.03, Math.min(0.97, drag.ox + (e.clientX - drag.sx) / window.innerWidth));
        c.y = Math.max(0.05, Math.min(0.97, drag.oy + (e.clientY - drag.sy) / window.innerHeight));
        self.apply();
      };
      this._up = function () { drag = null; };
      nodes.forEach(function (n) { n.addEventListener('pointerdown', self._down, true); });
      window.addEventListener('pointermove', this._move); window.addEventListener('pointerup', this._up);
      $('he-size').oninput = function () { if (!self.sel) return; self.layout[self.sel.getAttribute('data-ctl')].s = parseFloat(this.value); self.apply(); };
      $('he-opacity').oninput = function () { if (!self.sel) return; self.layout[self.sel.getAttribute('data-ctl')].o = parseFloat(this.value); self.apply(); };
      $('he-hide').onclick = function () { if (!self.sel) return; var c = self.layout[self.sel.getAttribute('data-ctl')]; c.h = !c.h; this.textContent = c.h ? 'Show' : 'Hide'; self.apply(); };
      $('he-restore').onclick = function () { for (var k in self.layout) self.layout[k].h = false; self.apply(); };
      $('he-reset').onclick = function () { self.layout = JSON.parse(JSON.stringify(DEFAULT_HUD)); self.apply(); };
      $('he-save').onclick = function () { self.save(); };
      $('he-profile').onchange = function () { Store.data.settings.hudProfile = parseInt(this.value, 10); Store.save(); self.load(); };
      $('he-done').onclick = function () {
        nodes.forEach(function (n) { n.removeEventListener('pointerdown', self._down, true); n.classList.remove('sel'); });
        window.removeEventListener('pointermove', self._move); window.removeEventListener('pointerup', self._up);
        document.body.classList.remove('editing');
        $('hud-editor').classList.add('hidden');
        self.save(); self.apply();
        if (onDone) onDone();
      };
    }
  };

  root.BMUI = UI; root.BMHud = Hud; root.BMHost = Host; root.BMStore = Store;
  UI.rankFor = rankFor; UI.levelFor = levelFor; UI.isUnlocked = isUnlocked; UI.stadiumUnlocked = stadiumUnlocked;
})(typeof self !== 'undefined' ? self : this);
