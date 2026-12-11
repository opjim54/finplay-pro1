/*
 * FinPlay Badminton Pro — match simulation (presentation-agnostic).
 *
 * Owns players, movement, swing timing, contact resolution, the live shuttle flight,
 * rally flow and the RulesEngine. The renderer/audio only *read* this state and the
 * event queue; they never decide outcomes. The same class runs headless in Node tests.
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) {
    var core = require('./bm_core.js'); var ai = require('./bm_ai.js');
    module.exports = factory(core, ai.BMPlan, ai.BMAI);
  } else root.BMMatch = factory(root.BMCore, root.BMPlan, root.BMAI);
})(typeof self !== 'undefined' ? self : this, function (BMCore, BMPlan, BMAI) {
  'use strict';
  var C = BMCore.COURT, HZ = BMCore.SIM_HZ, DT = 1 / HZ;
  var MOVE = BMPlan.MOVE, SWING = BMPlan.SWING;

  var REASON_TEXT = {
    WINNER: 'Winner', ACE: 'Service winner', OUT: 'Out', NET: 'Into the net', SERVE_NET: 'Serve into the net',
    SERVE_OUT: 'Service fault — out of service court', NOT_OVER: 'Did not cross the net', CEILING: 'Hit the ceiling',
    BODY: 'Shuttle hit the body', FAULT: 'Fault', MISS: 'Missed', FORFEIT: 'Forfeit', LET: 'Let'
  };

  function clamp(v, a, b) { return v < a ? a : (v > b ? b : v); }

  function Player(o) {
    this.id = o.id; this.side = o.side; this.name = o.name || ('Player ' + (o.id + 1));
    this.kind = o.kind || 'ai';            // 'human' | 'ai' | 'remote'
    this.level = o.level == null ? 2 : o.level;
    this.uid = o.uid || '';
    this.appearance = o.appearance || null;
    this.x = 0; this.z = BMCore.sideSign(o.side) * 3.5;
    this.vx = 0; this.vz = 0; this.mx = 0; this.mz = 0;
    this.facing = o.side === 0 ? Math.PI : 0; // yaw: 0 faces +Z
    this.speedFactor = o.kind === 'ai' ? BMAI.LEVELS[clamp(this.level, 0, 4)].speed : (o.speedFactor || 1);
    this.ai = o.kind === 'ai' ? new BMAI(this.level, (o.seed || 7) + o.id * 101) : null;
    this.swing = null;
    this.lastSwing = null;
    this.locked = false;                   // server is not allowed to move before serving
    this.splitAt = -1;
    this.stats = { hits: 0, smashes: 0, winners: 0, errors: 0, maxSmash: 0, drops: 0, clears: 0, nets: 0, perfect: 0 };
  }

  /**
   * cfg: { discipline, format, mode, seed, assist (0 off,1 low,2 high),
   *        players:[{id,side,kind,level,name,uid,appearance}], firstServer, bodyHits, online }
   */
  function Match(cfg) {
    this.cfg = cfg;
    this.discipline = cfg.discipline === 'doubles' ? 'doubles' : 'singles';
    this.mode = cfg.mode || 'ai';
    this.players = cfg.players.map(function (p) { return new Player(Object.assign({ seed: cfg.seed }, p)); });
    var ids = [[], []];
    this.players.forEach(function (p) { ids[p.side].push(p.id); });
    if (this.discipline === 'singles') ids = [[ids[0][0], ids[0][0]], [ids[1][0], ids[1][0]]];
    this.rules = new BMCore.RulesEngine({ format: cfg.format, discipline: this.discipline, firstServer: cfg.firstServer || 0, players: ids });
    this.rand = BMCore.rng(cfg.seed || 99);
    this.time = 0;
    this.phase = 'intro';
    this.phaseUntil = cfg.introSeconds == null ? 3.2 : cfg.introSeconds;
    this.flight = null;      // {path, side, byId, shot, step, id, isServe, serveInfo, startTime}
    this.flightSeq = 0;
    this.rallyHits = 0;
    this.rallyShots = [];    // compact hit events for online verification/replay
    this.longestRally = 0;
    this.events = [];
    this.lastPoint = null;
    this.paused = false;
    this.assist = cfg.assist == null ? 2 : cfg.assist;
    this.bodyHits = cfg.bodyHits !== false && !cfg.online;
    this.teamAttacking = -1;
    this.lastShotFrom = null;
    this.awaitRemote = false;   // online: our shot ended on the opponent's side, waiting for their verdict
    this.matchStart = 0;
    this.practice = cfg.practice || null;
    this.recorder = [];          // replay buffer (rendered snapshots pushed by presentation)
  }
  Match.REASON_TEXT = REASON_TEXT;

  Match.prototype.emit = function (e) { e.t = this.time; this.events.push(e); };
  Match.prototype.drainEvents = function () { var e = this.events; this.events = []; return e; };
  Match.prototype.byId = function (id) { for (var i = 0; i < this.players.length; i++) if (this.players[i].id === id) return this.players[i]; return null; };
  Match.prototype.sidePlayers = function (side) { return this.players.filter(function (p) { return p.side === side; }); };

  Match.prototype.serverPlayer = function () {
    var sid = this.rules.currentServerId();
    if (this.discipline === 'singles') return this.sidePlayers(sid)[0];
    return this.byId(sid);
  };
  Match.prototype.receiverPlayer = function () {
    var rid = this.rules.receiverId();
    if (this.discipline === 'singles') return this.sidePlayers(rid)[0];
    return this.byId(rid);
  };

  // ------------------------------------------------------------ positions
  Match.prototype.placeForServe = function () {
    var r = this.rules, srv = this.serverPlayer(), rcv = this.receiverPlayer();
    var court = r.serveCourt();
    var sSide = srv.side, rSide = rcv.side;
    var cs = court === 'R' ? 1 : -1;
    var dbl = this.discipline === 'doubles';
    var put = function (p, x, z) { p.x = x; p.z = z; p.vx = 0; p.vz = 0; p.swing = null; p.locked = false; };
    put(srv, cs * BMCore.rightSign(sSide) * 0.55, BMCore.sideSign(sSide) * (C.SHORT_SERVICE + (dbl ? 0.5 : 1.05)));
    put(rcv, cs * BMCore.rightSign(rSide) * (dbl ? 0.75 : 0.95), BMCore.sideSign(rSide) * (dbl ? 2.65 : 3.25));
    srv.locked = true;
    var self = this;
    this.players.forEach(function (p) {
      if (p === srv || p === rcv) return;
      if (p.side === sSide) put(p, 0, BMCore.sideSign(sSide) * 4.5);
      else put(p, -cs * BMCore.rightSign(rSide) * 1.1, BMCore.sideSign(rSide) * 3.9);
    });
    this.players.forEach(function (p) { p.facing = p.side === 0 ? Math.PI : 0; p.ai && (p.ai.state = 'idle'); });
    this.serveReadyAt = this.time;
  };

  // ------------------------------------------------------------ control API
  /** Movement intent in world space; magnitude 0..1 */
  Match.prototype.setInput = function (id, mx, mz) {
    var p = this.byId(id); if (!p) return;
    var m = Math.sqrt(mx * mx + mz * mz);
    if (m > 1) { mx /= m; mz /= m; }
    p.mx = mx; p.mz = mz;
  };

  /** True when this player can currently serve. */
  Match.prototype.canServe = function (id) {
    return this.phase === 'preServe' && this.serverPlayer().id === id && !this.serverPlayer().swing;
  };

  Match.prototype.incomingFor = function (p) {
    return this.flight && this.flight.side !== p.side && !this.flight.done;
  };

  /** Predicted contact zone for contextual HUD buttons ('serve'|'over'|'mid'|'low'|null). */
  Match.prototype.contextFor = function (id) {
    var p = this.byId(id); if (!p) return null;
    if (this.canServe(id)) return { zone: 'serve' };
    if (!this.incomingFor(p)) return null;
    var plan = BMPlan.planContact(this.flight.path, p, this.flight.step, 'auto', { canJump: true, minLead: 0.05 });
    if (!plan) return { zone: 'none' };
    var y = plan.p[1];
    var fam = y >= 1.9 ? 'over' : (y >= 0.9 ? 'mid' : 'low');
    return { zone: fam, y: y, t: plan.t, nearNet: Math.abs(plan.p[2]) < 2.3, plan: plan };
  };

  /**
   * A player presses a shot / serve button. aim: {x:-1..1 (left..right from own view), depth:-1..1}
   * extra: {prefer, jump, timingRef}
   */
  Match.prototype.press = function (id, button, aim, extra) {
    var p = this.byId(id); if (!p) return { ok: false, why: 'no player' };
    extra = extra || {};
    aim = aim || { x: 0, depth: 0 };
    if (this.phase === 'preServe') {
      if (!this.canServe(id)) return { ok: false, why: 'not your serve' };
      var sb = button.indexOf('SERVE') === 0 ? button : ({ CLEAR: 'SERVE_HIGH', SMASH: 'SERVE_FLICK', DROP: 'SERVE_LOW', NET: 'SERVE_LOW', DRIVE: 'SERVE_FLICK' }[button] || 'SERVE_HIGH');
      var w = SWING.serve;
      p.swing = { button: sb, shot: sb, family: 'serve', hand: BMCore.SHOTS[sb].backhand ? 'back' : 'fore', aim: aim,
        pressTime: this.time, start: this.time, contactTime: this.time + w, end: this.time + w + 0.45, serve: true, done: false, timingErr: 0, late: 0 };
      this.phase = 'serving';
      this.emit({ type: 'swingStart', id: id, family: 'serve', shot: sb });
      return { ok: true };
    }
    if (p.swing && !p.swing.done) return { ok: false, why: 'already swinging' };
    if (!this.incomingFor(p)) {
      // shadow swing (no shuttle coming) — purely cosmetic, still blocks double input
      p.swing = { button: button, family: 'over', hand: 'fore', start: this.time, contactTime: this.time + 0.22, end: this.time + 0.6, whiff: true, done: false, aim: aim };
      this.emit({ type: 'swingStart', id: id, family: 'over', whiff: true });
      return { ok: false, why: 'nothing to hit' };
    }
    var prefer = extra.prefer || ({ SMASH: 'high', CLEAR: 'high', DROP: 'high', NET: 'early', DRIVE: 'auto' }[button] || 'auto');
    var mayJump = button === 'SMASH' && (p.kind !== 'ai' || !!extra.jump);
    var plan = BMPlan.planContact(this.flight.path, p, this.flight.step, prefer, { canJump: mayJump, minLead: 0.04 });
    if (!plan) {
      // cannot reach: desperate swing towards where it will be — will whiff unless player gets lucky
      var end = this.flight.path.steps - 2;
      var pe = BMPlan.at(this.flight.path, end);
      plan = { n: end, p: pe, t: (end - this.flight.step) / HZ, stance: { x: pe[0], z: pe[2] }, lunge: true, desperate: true };
    }
    var contactY = plan.p[1];
    var distNet = Math.abs(plan.p[2]);
    var willJump = mayJump && contactY > MOVE.REACH_TOP - 0.05;
    var concrete = BMCore.resolveShot(button, contactY, distNet, { jumping: willJump });
    var family = BMPlan.familyFor(concrete, contactY);
    var windup = SWING[family] || 0.2;
    var contactTime = this.time + plan.t;
    var idealPress = contactTime - windup;
    var timingErr = Math.abs(this.time - idealPress);
    var late = Math.max(0, windup - plan.t);
    // forehand/backhand from where the shuttle will be relative to the player's facing
    var rs = BMCore.rightSign(p.side);
    var rel = (plan.p[0] - (plan.stance ? plan.stance.x : p.x)) * rs;
    var hand = (family === 'over') ? (rel < -0.55 ? 'back' : 'fore') : (rel < -0.05 ? 'back' : 'fore');
    p.swing = {
      button: button, shot: concrete, family: family, hand: hand, plan: plan, aim: aim,
      pressTime: this.time, start: Math.max(this.time, contactTime - windup), contactTime: contactTime,
      end: contactTime + 0.42, contactStep: plan.n, flightId: this.flight.id,
      timingErr: extra.timingErrOverride != null ? extra.timingErrOverride : timingErr, late: late,
      jump: willJump, lunge: plan.lunge, done: false
    };
    this.emit({ type: 'swingArmed', id: id, shot: concrete, family: family, contactTime: contactTime, late: late, timingErr: timingErr });
    return { ok: true, shot: concrete, plan: plan };
  };

  // ------------------------------------------------------------ flights
  Match.prototype.startFlight = function (p0, v0, side, byId, shot, isServe, serveInfo, startStep) {
    var path = BMPlan.buildPath(p0, v0);
    this.flightSeq++;
    this.flight = { path: path, side: side, byId: byId, shot: shot, step: Math.min(startStep || 0, path.steps - 1), id: this.flightSeq,
      isServe: !!isServe, serveInfo: serveInfo || null, startTime: this.time, done: false, p0: p0, v0: v0, acc: 0 };
    this.lastShotFrom = { side: side, x: p0[0], z: p0[2] };
    this.awaitRemote = false;
    return this.flight;
  };

  /** Execute a hit for player p at the current flight step (or serve contact). */
  Match.prototype.executeHit = function (p, sw, contact) {
    var isServe = !!sw.serve;
    var shot = sw.shot;
    var rs = BMCore.rightSign(p.side);
    var contactY = contact[1];
    if (!isServe) shot = BMCore.resolveShot(sw.button, contactY, Math.abs(contact[2]), { jumping: sw.jump });
    var spec = BMCore.SHOTS[shot];
    var dx = contact[0] - p.x, dz = contact[2] - p.z;
    var reachDist = Math.sqrt(dx * dx + dz * dz);
    var back = (p.vz * BMCore.sideSign(p.side)); // + = moving away from net
    var skill = p.kind === 'ai' ? 1 : 1;
    var q = isServe ? Math.max(0.55, 1 - sw.timingErr) : BMPlan.quality({
      timingErr: sw.timingErr, late: sw.late, lunge: sw.lunge || reachDist > MOVE.REACH + 0.15, reachDist: reachDist,
      contactY: contactY, shot: shot, backpedal: back, skill: skill
    });
    if (sw.forcedQuality != null) q = sw.forcedQuality;
    // lunging / stretched players cannot attack: convert to defensive shots
    if (!isServe && (sw.lunge || reachDist > MOVE.REACH + 0.2) && spec && spec.attack && contactY < 2.4) {
      shot = contactY < 0.9 ? 'LIFT' : 'BLOCK'; spec = BMCore.SHOTS[shot];
    }
    var sc = isServe ? this.rules.serveCourt() : null;
    var tgt = BMCore.targetFor(shot, p.side, clamp(sw.aim.x || 0, -1, 1), clamp(sw.aim.depth || 0, -1, 1), this.discipline, isServe, sc);
    // contact quality turns into placement error and pace
    var errR = (1 - q) * (isServe ? 0.6 : 1.05);
    var ang = this.rand() * Math.PI * 2;
    var er = errR * Math.sqrt(this.rand());
    tgt.x += Math.cos(ang) * er; tgt.z += Math.sin(ang) * er * 0.8;
    var power = 0.84 + 0.21 * q;
    var solved = BMCore.solveShot(shot, contact, tgt.x, tgt.z, power, { assistClearance: q > 0.38 || p.kind === 'human' });
    var v0 = solved.v0;
    var serveInfo = isServe ? { isServe: true, receiverSide: 1 - p.side, court: sc } : null;
    var speedKmh = Math.round(Math.sqrt(v0[0] * v0[0] + v0[1] * v0[1] + v0[2] * v0[2]) * 3.6);
    var hitEvt = { side: p.side, by: p.id, shot: shot, n: isServe ? 0 : this.flight.step, v0: v0, hp: [BMCore.r3(p.x), BMCore.r3(p.z)] };
    if (isServe) hitEvt.p0 = [BMCore.r3(contact[0]), BMCore.r3(contact[1]), BMCore.r3(contact[2])];
    this.rallyShots.push(hitEvt);
    this.rallyHits++;
    p.stats.hits++;
    if (spec.attack) { p.stats.smashes++; if (speedKmh > p.stats.maxSmash) p.stats.maxSmash = speedKmh; }
    if (shot.indexOf('DROP') >= 0) p.stats.drops++;
    if (shot.indexOf('CLEAR') >= 0 || shot === 'LIFT') p.stats.clears++;
    if (shot === 'NET_SHOT' || shot === 'NET_KILL') p.stats.nets++;
    if (q > 0.92) p.stats.perfect++;
    this.teamAttacking = spec.attack || shot === 'DRIVE' || shot === 'PUSH' ? p.side : (shot === 'LIFT' || shot === 'CLEAR' ? 1 - p.side : this.teamAttacking);
    var startP = isServe ? hitEvt.p0 : [contact[0], contact[1], contact[2]];
    this.startFlight(startP, v0, p.side, p.id, shot, isServe, serveInfo, 0);
    this.emit({ type: 'hit', id: p.id, side: p.side, shot: shot, quality: q, speedKmh: speedKmh, family: sw.family, hand: sw.hand,
      contact: startP, isServe: isServe, perfect: q > 0.92, rally: this.rallyHits, net: hitEvt });
    return hitEvt;
  };

  /** Apply a hit that arrived from the network (already validated by the caller). */
  Match.prototype.applyRemoteHit = function (h, catchUpSteps) {
    var p = this.byId(h.by); if (!p) return false;
    var contact;
    if (h.p0) contact = h.p0;
    else {
      if (!this.flight) return false;
      var st = BMCore.stateAtStep(this.flight.p0, this.flight.v0, h.n);
      contact = [st.px, st.py, st.pz];
    }
    if (h.hp) { p.x = h.hp[0]; p.z = h.hp[1]; }
    var isServe = BMCore.SHOTS[h.shot] && BMCore.SHOTS[h.shot].serve;
    var sc = isServe ? this.rules.serveCourt() : null;
    p.swing = { button: h.shot, shot: h.shot, family: BMPlan.familyFor(h.shot, contact[1]), hand: 'fore', start: this.time - 0.2, contactTime: this.time, end: this.time + 0.4, done: true, aim: {} };
    if (isServe) this.phase = 'rally';
    this.rallyShots.push(h); this.rallyHits++;
    p.stats.hits++;
    var spec = BMCore.SHOTS[h.shot];
    var sp = Math.round(Math.sqrt(h.v0[0] * h.v0[0] + h.v0[1] * h.v0[1] + h.v0[2] * h.v0[2]) * 3.6);
    if (spec.attack) { p.stats.smashes++; p.stats.maxSmash = Math.max(p.stats.maxSmash, sp); }
    this.startFlight(contact, h.v0, p.side, p.id, h.shot, isServe, isServe ? { isServe: true, receiverSide: 1 - p.side, court: sc } : null, catchUpSteps || 0);
    this.emit({ type: 'hit', id: p.id, side: p.side, shot: h.shot, quality: 0.9, speedKmh: sp, family: p.swing.family, hand: 'fore', contact: contact, isServe: isServe, remote: true, rally: this.rallyHits });
    return true;
  };

  // ------------------------------------------------------------ rally end
  Match.prototype.endRally = function (winSide, reason, detail) {
    if (this.phase === 'pointOver' || this.phase === 'matchOver') return null;
    var loserSide = 1 - winSide;
    var hitter = this.flight ? this.byId(this.flight.byId) : null;
    if (hitter) {
      if (hitter.side === winSide && (reason === 'WINNER' || reason === 'ACE')) hitter.stats.winners++;
      if (hitter.side === loserSide && reason !== 'WINNER') hitter.stats.errors++;
    }
    this.longestRally = Math.max(this.longestRally, this.rallyHits);
    var ev = this.rules.awardRally(winSide, reason);
    var pt = { winSide: winSide, reason: reason, text: REASON_TEXT[reason] || reason, rally: this.rallyHits, ev: ev, shots: this.rallyShots.slice(), detail: detail || null };
    this.lastPoint = pt;
    if (this.flight) this.flight.done = true;
    this.phase = ev.matchWon ? 'pointOverFinal' : 'pointOver';
    this.phaseUntil = this.time + (ev.matchWon ? 2.6 : 2.2);
    this.players.forEach(function (p) { p.swing = null; p.mx = 0; p.mz = 0; });
    this.emit({ type: 'point', point: pt });
    return pt;
  };

  Match.prototype.adjudicateFlight = function () {
    var f = this.flight;
    return BMCore.adjudicate(f.path.end, f.side, this.discipline, f.serveInfo);
  };

  // ------------------------------------------------------------ update
  Match.prototype.update = function (dt) {
    if (this.paused) return;
    dt = Math.min(dt, 0.05);
    this.time += dt;
    var self = this;
    // phase transitions
    if (this.phase === 'intro' && this.time >= this.phaseUntil) { this.phase = 'preServe'; this.placeForServe(); this.matchStart = this.time; this.emit({ type: 'serveReady' }); }
    if ((this.phase === 'pointOver' || this.phase === 'pointOverFinal') && this.time >= this.phaseUntil) this.afterPoint();
    if (this.phase === 'break' && this.time >= this.phaseUntil) { this.phase = 'preServe'; this.placeForServe(); this.emit({ type: 'serveReady' }); }

    // AI decisions
    this.players.forEach(function (p) { if (p.ai) self.updateAI(p); });

    // movement
    this.players.forEach(function (p) { self.movePlayer(p, dt); });

    // serve contact
    if (this.phase === 'serving') {
      var srv = this.serverPlayer();
      if (srv.swing && !srv.swing.done && this.time >= srv.swing.contactTime) {
        srv.swing.done = true;
        var rs = BMCore.rightSign(srv.side), ss = BMCore.sideSign(srv.side);
        var bh = BMCore.SHOTS[srv.swing.shot].backhand;
        var y = srv.swing.shot === 'SERVE_HIGH' ? 0.92 : 1.04;
        var cz = srv.z - ss * 0.42;
        if (cz * ss < C.SHORT_SERVICE + 0.05) cz = ss * (C.SHORT_SERVICE + 0.05);
        var contact = [srv.x + rs * (bh ? 0.05 : 0.32), y, cz];
        srv.locked = false;
        this.phase = 'rally';
        this.rallyHits = 0; this.rallyShots = [];
        var sEvt = this.executeHit(srv, srv.swing, contact);
        if (this.onLocalHit) this.onLocalHit(sEvt, srv);
      }
    }

    // shuttle at 240 Hz fixed steps
    if (this.flight && !this.flight.done && (this.phase === 'rally')) {
      this.flight.acc += dt;
      while (this.flight.acc >= DT && !this.flight.done) {
        this.flight.acc -= DT;
        this.flight.step++;
        if (this.checkContacts()) break;
        if (this.bodyHits && this.checkBody()) break;
        if (this.flight.step >= this.flight.path.steps) { this.onFlightEnd(); break; }
      }
    }
    // finish swing bookkeeping
    this.players.forEach(function (p) {
      if (p.swing && self.time > p.swing.end) { p.lastSwing = p.swing; p.swing = null; }
    });
  };

  Match.prototype.checkContacts = function () {
    var f = this.flight;
    for (var i = 0; i < this.players.length; i++) {
      var p = this.players[i];
      var sw = p.swing;
      if (!sw || sw.done || sw.whiff || sw.serve || p.kind === 'remote' || p.puppet) continue;
      if (sw.flightId !== f.id || f.side === p.side) continue;
      if (f.step < sw.contactStep) continue;
      sw.done = true;
      var c = BMPlan.at(f.path, f.step);
      var dx = c[0] - p.x, dz = c[2] - p.z;
      var reach = Math.sqrt(dx * dx + dz * dz);
      var maxReach = (sw.lunge ? MOVE.LUNGE_REACH : MOVE.REACH + 0.24) + (sw.jump ? 0.15 : 0);
      var maxY = MOVE.REACH_TOP + (sw.jump ? MOVE.JUMP_EXTRA : 0.12);
      if (reach > maxReach || c[1] > maxY || c[1] < 0.04 || c[2] * BMCore.sideSign(p.side) < -0.02) {
        sw.whiff = true;
        this.emit({ type: 'whiff', id: p.id, reach: reach });
        continue;
      }
      // in doubles a teammate's swing that comes later simply whiffs
      this.players.forEach(function (o) { if (o !== p && o.side === p.side && o.swing && !o.swing.done) { o.swing.done = true; o.swing.whiff = true; } });
      sw.lunge = sw.lunge || reach > MOVE.REACH + 0.14;
      var evt = this.executeHit(p, sw, c);
      if (this.onLocalHit) this.onLocalHit(evt, p);
      return true;
    }
    return false;
  };

  Match.prototype.checkBody = function () {
    var f = this.flight;
    var c = BMPlan.at(f.path, f.step);
    if (c[1] < 0.55 || c[1] > 1.65) return false;
    for (var i = 0; i < this.players.length; i++) {
      var p = this.players[i];
      if (p.side === f.side || (p.swing && !p.swing.whiff)) continue;
      var dx = c[0] - p.x, dz = c[2] - p.z;
      if (dx * dx + dz * dz < 0.17 * 0.17) {
        this.flight.done = true;
        this.emit({ type: 'bodyHit', id: p.id });
        this.endRally(f.side, 'BODY');
        return true;
      }
    }
    return false;
  };

  Match.prototype.onFlightEnd = function () {
    var f = this.flight;
    f.done = true;
    var end = f.path.end;
    this.emit({ type: 'land', x: end.x, z: end.z, kind: end.type, side: f.side, netCord: end.netCord });
    if (this.cfg.online && this.onlineShouldWait && this.onlineShouldWait(f)) { this.awaitRemote = true; return; }
    if (this.practice && this.onPracticeLand) { this.onPracticeLand(f, this.adjudicateFlight()); return; }
    var adj = this.adjudicateFlight();
    var pt = this.endRally(adj.winSide, adj.reason, { land: [end.x, end.z] });
    if (pt && this.onLocalRallyEnd) this.onLocalRallyEnd(pt);
  };

  Match.prototype.afterPoint = function () {
    var ev = this.lastPoint && this.lastPoint.ev;
    if (this.rules.matchOver) {
      this.phase = 'matchOver';
      this.emit({ type: 'matchOver', winner: this.rules.winner });
      return;
    }
    this.flight = null;
    if (ev && (ev.gameWon || ev.interval || ev.changeEnds)) {
      this.phase = 'break';
      var dur = ev.gameWon ? 6 : (ev.interval ? 4.5 : 3.5);
      if (this.cfg.shortBreaks) dur = Math.min(dur, 2.5);
      this.phaseUntil = this.time + dur;
      this.emit({ type: 'break', gameWon: ev.gameWon, interval: ev.interval, changeEnds: ev.changeEnds, ev: ev });
      return;
    }
    this.phase = 'preServe';
    this.placeForServe();
    this.emit({ type: 'serveReady' });
  };

  Match.prototype.skipBreak = function () { if (this.phase === 'break') this.phaseUntil = this.time; };

  // ------------------------------------------------------------ movement
  Match.prototype.movePlayer = function (p, dt) {
    var ss = BMCore.sideSign(p.side);
    var vmax = MOVE.MAX_SPEED * p.speedFactor;
    var tx = 0, tz = 0;
    var frozen = this.phase === 'intro' || this.phase === 'pointOver' || this.phase === 'pointOverFinal' || this.phase === 'break' || this.phase === 'matchOver';
    if (p.locked || frozen) {
      tx = 0; tz = 0;
    } else if (p.kind === 'human') {
      tx = p.mx * vmax; tz = p.mz * vmax;
      // Smooth footwork assist: helps align with armed swing OR incoming shuttle without fighting joystick
      var sw = p.swing;
      var stickIdle = Math.abs(p.mx) < 0.12 && Math.abs(p.mz) < 0.12;
      if (this.assist > 0) {
        var assistStance = null, assistT = 0.25, w = 0;
        if (sw && !sw.done && sw.plan && sw.plan.stance) {
          assistStance = sw.plan.stance;
          assistT = Math.max(0.05, sw.contactTime - this.time);
          w = this.assist === 2 ? (stickIdle ? 0.92 : 0.65) : (stickIdle ? 0.65 : 0.35);
        } else if (this.assist === 2 && this.incomingFor(p) && this.flight) {
          var autoPlan = BMPlan.planContact(this.flight.path, p, this.flight.step, 'auto', { canJump: true, minLead: 0.04 });
          if (autoPlan && autoPlan.stance) {
            assistStance = autoPlan.stance;
            assistT = Math.max(0.08, autoPlan.t);
            w = stickIdle ? 0.72 : 0.35;
          }
        }
        if (assistStance && w > 0) {
          var dx = assistStance.x - p.x, dz = assistStance.z - p.z;
          var d = Math.sqrt(dx * dx + dz * dz);
          var radius = this.assist === 2 ? 3.2 : 1.3;
          if (d > 0.05 && d < radius) {
            var need = Math.min(vmax, d / assistT * 1.15 + 0.45);
            tx = tx * (1 - w) + (dx / d) * need * w;
            tz = tz * (1 - w) + (dz / d) * need * w;
          }
        }
      }
    } else if (p.ai || p.kind === 'remote' || p.puppet) {
      var mv = p.aiMove;
      if (mv) {
        var ddx = mv.x - p.x, ddz = mv.z - p.z, dd = Math.sqrt(ddx * ddx + ddz * ddz);
        if (dd > 0.05) {
          var sp = Math.min(vmax, dd * 4.2);
          if (p.swing && !p.swing.done) { var tr = Math.max(0.05, p.swing.contactTime - this.time); sp = Math.min(vmax, Math.max(sp, dd / tr * 1.1)); }
          tx = ddx / dd * sp; tz = ddz / dd * sp;
        }
      }
    }
    // acceleration-limited velocity
    var ax = tx - p.vx, az = tz - p.vz;
    var am = Math.sqrt(ax * ax + az * az);
    var maxDv = MOVE.ACCEL * dt * (am > 0 && (tx * p.vx + tz * p.vz) < 0 ? 1.25 : 1);
    if (am > maxDv) { ax = ax / am * maxDv; az = az / am * maxDv; }
    p.vx += ax; p.vz += az;
    var spd = Math.sqrt(p.vx * p.vx + p.vz * p.vz);
    if (spd > vmax) { p.vx *= vmax / spd; p.vz *= vmax / spd; }
    p.x += p.vx * dt; p.z += p.vz * dt;
    // own half, cannot touch the net
    var zz = p.z * ss;
    if (zz < 0.32) { p.z = ss * 0.32; if (p.vz * ss < 0) p.vz = 0; }
    if (zz > 7.8) { p.z = ss * 7.8; if (p.vz * ss > 0) p.vz = 0; }
    if (p.x > 3.9) { p.x = 3.9; p.vx = Math.min(0, p.vx); }
    if (p.x < -3.9) { p.x = -3.9; p.vx = Math.max(0, p.vx); }
    // doubles: teammates don't overlap
    for (var i = 0; i < this.players.length; i++) {
      var o = this.players[i];
      if (o === p || o.side !== p.side) continue;
      var ox = p.x - o.x, oz = p.z - o.z, od = Math.sqrt(ox * ox + oz * oz);
      if (od < 0.55 && od > 1e-4) { var push = (0.55 - od) * 0.5; p.x += ox / od * push; p.z += oz / od * push; }
    }
    // facing: towards the net, smoothly turning towards shuttle during swing (wrapped angle diff!)
    var wantYaw = p.side === 0 ? Math.PI : 0;
    if (p.swing && p.swing.plan) {
      var c = p.swing.plan.p;
      var fx = c[0] - p.x, fz = (c[2] - p.z);
      if (fx * fx + fz * fz > 0.04) {
        var targetA = Math.atan2(fx, fz);
        var diffA = targetA - wantYaw;
        while (diffA > Math.PI) diffA -= Math.PI * 2;
        while (diffA < -Math.PI) diffA += Math.PI * 2;
        wantYaw += diffA * 0.35;
      }
    }
    var dy = wantYaw - p.facing;
    while (dy > Math.PI) dy -= Math.PI * 2;
    while (dy < -Math.PI) dy += Math.PI * 2;
    p.facing += dy * Math.min(1, dt * 10);
  };

  // ------------------------------------------------------------ AI glue
  Match.prototype.updateAI = function (p) {
    if (p.puppet) return;
    var f = this.flight;
    var self = this;
    var partner = this.players.filter(function (o) { return o.side === p.side && o !== p; })[0] || null;
    var opponents = this.players.filter(function (o) { return o.side !== p.side; });
    var isMyServe = this.phase === 'preServe' && this.serverPlayer() === p;
    var ctx = {
      now: this.time, nowStep: f ? f.step : 0, path: f && this.phase === 'rally' ? f.path : null, pathId: f ? f.id : -1,
      flightSide: f ? f.side : -1, flightDone: f ? f.done : true, discipline: this.discipline, partner: partner,
      opponents: opponents, isMyServe: isMyServe, lastShotFrom: this.lastShotFrom, teamAttacking: this.teamAttacking,
      underPressure: f && BMCore.SHOTS[f.shot] && BMCore.SHOTS[f.shot].attack
    };
    if (partner && f && this.phase === 'rally') {
      ctx.teamResponsible = function (me) {
        // serve must be returned by the designated receiver
        if (f.isServe) return me === self.receiverPlayer();
        var end = f.path.end;
        var mine = Math.hypot(me.x - end.x, me.z - end.z), his = Math.hypot(partner.x - end.x, partner.z - end.z);
        if (partner.swing && !partner.swing.done) return false;
        if (me.swing && !me.swing.done) return true;
        return mine <= his + 0.05;
      };
    } else if (f && f.isServe && this.phase === 'rally') {
      ctx.teamResponsible = function (me) { return me === self.receiverPlayer(); };
    }
    if (this.phase !== 'rally' && !isMyServe) {
      if (this.phase === 'preServe') p.aiMove = null;
      return;
    }
    var out = p.ai.update(p, ctx);
    p.aiMove = out.move;
    if (out.press) {
      if (isMyServe) this.press(p.id, out.press.button, out.press.aim);
      else if (!p.swing || p.swing.done) this.press(p.id, out.press.button, out.press.aim, { prefer: out.press.prefer, jump: out.press.jump });
    }
  };

  // ------------------------------------------------------------ summary
  Match.prototype.summary = function () {
    var r = this.rules;
    return {
      winner: r.winner, games: r.games.map(function (g) { return g.score.slice(); }), score: r.score.slice(),
      durationSec: Math.round(this.time - this.matchStart), longestRally: this.longestRally,
      players: this.players.map(function (p) { return { id: p.id, side: p.side, name: p.name, kind: p.kind, stats: Object.assign({}, p.stats) }; }),
      format: r.format.id, discipline: this.discipline, rallies: r.rallies
    };
  };

  return Match;
});
