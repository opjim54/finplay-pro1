/*
 * FynPlay Badminton Pro — deterministic core
 * ------------------------------------------------------------
 *  - Regulation court geometry
 *  - Centralised badminton rules engine (3x21 legacy + BWF 3x15)
 *  - Drag-based shuttlecock flight model with swept collision
 *  - Shot catalogue + launch solver
 *  - Rally / event validation used by online play and the Cloud Function
 *
 * Pure JS, no DOM, no Math.random, no trig inside the simulation loop, so the
 * same input produces bit-identical trajectories on every V8 / Node runtime.
 * Works in the WebView (window.BMCore) and in Node (module.exports).
 *
 * Axes: X = court width, Y = up, Z = court length. Net plane is z = 0.
 * Side 0 ("A") owns z > 0 and faces -Z. Side 1 ("B") owns z < 0 and faces +Z.
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory();
  else root.BMCore = factory();
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  // ---------------------------------------------------------------- court
  var COURT = {
    LENGTH: 13.40,
    HALF_LENGTH: 6.70,
    DOUBLES_WIDTH: 6.10,
    DOUBLES_HALF_WIDTH: 3.05,
    SINGLES_WIDTH: 5.18,
    SINGLES_HALF_WIDTH: 2.59,
    SHORT_SERVICE: 1.98,            // distance from net
    DOUBLES_LONG_SERVICE: 5.94,     // 6.70 - 0.76
    LINE_WIDTH: 0.04,
    NET_HEIGHT_CENTER: 1.524,
    NET_HEIGHT_POST: 1.55,
    NET_POST_X: 3.05,
    NET_TAPE: 0.075,                // white tape band (75 mm, folded)
    CEILING: 12.0
  };

  function halfWidth(discipline) {
    return discipline === 'doubles' ? COURT.DOUBLES_HALF_WIDTH : COURT.SINGLES_HALF_WIDTH;
  }

  // Net sags from 1.55 m at the posts to 1.524 m at centre: parabola in x.
  function netHeightAt(x) {
    var t = x / COURT.NET_POST_X;
    if (t < -1) t = -1; else if (t > 1) t = 1;
    return COURT.NET_HEIGHT_CENTER + (COURT.NET_HEIGHT_POST - COURT.NET_HEIGHT_CENTER) * t * t;
  }

  /** +1 for side 0 (z>0), -1 for side 1 (z<0) */
  function sideSign(side) { return side === 0 ? 1 : -1; }
  /** world X of a player's right hand side when facing the net */
  function rightSign(side) { return side === 0 ? 1 : -1; }

  function isInCourt(x, z, side, discipline) {
    // side = side the shuttle must land on
    var hw = halfWidth(discipline);
    if (x < -hw || x > hw) return false;
    if (side === 0) return z >= 0 && z <= COURT.HALF_LENGTH;
    return z <= 0 && z >= -COURT.HALF_LENGTH;
  }

  /**
   * Service court test. court: 'R' | 'L' of the RECEIVING side (its own right/left).
   * Singles: long & narrow. Doubles: short & wide.
   */
  function isInServiceCourt(x, z, receiverSide, court, discipline) {
    var s = sideSign(receiverSide);
    var az = z * s; // distance into receiver half
    var back = discipline === 'doubles' ? COURT.DOUBLES_LONG_SERVICE : COURT.HALF_LENGTH;
    if (az < COURT.SHORT_SERVICE || az > back) return false;
    var hw = halfWidth(discipline);
    var rx = x * rightSign(receiverSide); // + = receiver's right
    if (court === 'R') return rx >= 0 && rx <= hw;
    return rx <= 0 && rx >= -hw;
  }

  // ------------------------------------------------------------ physics
  // F_drag = -0.5 * rho * Cd * A * |v| * v   ->   a = -K |v| v
  var AERO = {
    RHO: 1.2,             // air density kg/m^3
    CD: 0.52,             // tuned so terminal velocity ~= 6.7 m/s (measured feather shuttles 6.5-6.9)
    AREA: 0.00363,        // 68 mm skirt diameter
    MASS: 0.0052,         // 5.2 g
    G: 9.81
  };
  AERO.K = 0.5 * AERO.RHO * AERO.CD * AERO.AREA / AERO.MASS;
  AERO.TERMINAL = Math.sqrt(AERO.G / AERO.K);

  var SIM_HZ = 240;
  var SIM_DT = 1 / SIM_HZ;
  var MAX_FLIGHT_STEPS = SIM_HZ * 8;

  function r3(v) { return Math.round(v * 1000) / 1000; }

  /** Advance one fixed step. Semi-implicit Euler (stable at 240 Hz for v<=110 m/s). */
  function stepShuttle(s) {
    var vx = s.vx, vy = s.vy, vz = s.vz;
    var sp = Math.sqrt(vx * vx + vy * vy + vz * vz);
    var kd = AERO.K * sp;
    // implicit drag factor keeps very high speed smashes stable
    var f = 1 / (1 + kd * SIM_DT);
    vx = vx * f;
    vy = (vy - AERO.G * SIM_DT) * f;
    vz = vz * f;
    s.px += vx * SIM_DT; s.py += vy * SIM_DT; s.pz += vz * SIM_DT;
    s.vx = vx; s.vy = vy; s.vz = vz;
    s.n += 1;
    return s;
  }

  function makeShuttle(p0, v0) {
    return { px: p0[0], py: p0[1], pz: p0[2], vx: v0[0], vy: v0[1], vz: v0[2], n: 0 };
  }

  /**
   * Simulate a whole flight with swept (segment) collision against net, floor and ceiling
   * so nothing can tunnel even at 100+ m/s. Returns the terminal event.
   * result: { type:'floor'|'net'|'ceiling'|'timeout', n, x, y, z, netCord:boolean }
   */
  function simulateFlight(p0, v0, opts) {
    opts = opts || {};
    var s = makeShuttle(p0, v0);
    var maxN = opts.maxSteps || MAX_FLIGHT_STEPS;
    var netCord = false;
    var record = opts.record ? [] : null;
    var stopAt = opts.stopAt == null ? -1 : opts.stopAt;
    while (s.n < maxN) {
      if (s.n === stopAt) return { type: 'state', n: s.n, x: s.px, y: s.py, z: s.pz, s: s, netCord: netCord };
      var ox = s.px, oy = s.py, oz = s.pz;
      stepShuttle(s);
      if (record && (s.n % (opts.recordEvery || 4) === 0)) record.push([s.px, s.py, s.pz]);
      // net plane crossing (swept)
      if ((oz > 0 && s.pz <= 0) || (oz < 0 && s.pz >= 0)) {
        var t = oz / (oz - s.pz);
        var cx = ox + (s.px - ox) * t;
        var cy = oy + (s.py - oy) * t;
        if (Math.abs(cx) <= COURT.NET_POST_X + 0.02) {
          var nh = netHeightAt(cx);
          if (cy <= nh) {
            if (cy > nh - COURT.NET_TAPE * 0.45 && Math.abs(s.vz) > 3.0) {
              // net cord: shuttle clips the tape, loses most speed but dribbles over
              netCord = true;
              s.px = cx; s.py = nh + 0.01; s.pz = s.pz > 0 ? 0.005 : -0.005;
              s.vx *= 0.15; s.vz *= 0.12; s.vy = Math.abs(s.vy) * 0.1 + 0.4;
            } else {
              return { type: 'net', n: s.n, x: cx, y: cy, z: oz > 0 ? 0.02 : -0.02, netCord: netCord, path: record, fromSide: oz > 0 ? 0 : 1 };
            }
          }
        }
      }
      if (s.py <= 0) {
        var tf = oy / (oy - s.py);
        return { type: 'floor', n: s.n, x: ox + (s.px - ox) * tf, y: 0, z: oz + (s.pz - oz) * tf, netCord: netCord, path: record };
      }
      if (s.py >= COURT.CEILING) {
        return { type: 'ceiling', n: s.n, x: s.px, y: s.py, z: s.pz, netCord: netCord, path: record };
      }
    }
    return { type: 'timeout', n: s.n, x: s.px, y: s.py, z: s.pz, netCord: netCord, path: record };
  }

  /** Shuttle state after exactly n steps, applying the same net-cord handling as a full flight. */
  function stateAtStep(p0, v0, n) {
    var r = simulateFlight(p0, v0, { stopAt: n, maxSteps: Math.max(n + 1, 1) });
    if (r.s) return r.s;
    var s = makeShuttle([r.x, r.y, r.z], [0, 0, 0]); s.n = r.n; s.ended = r.type;
    return s;
  }

  // ------------------------------------------------------------ shots
  /*
   * Each shot is defined by HOW it is solved:
   *   solve:'speed'  -> elevation fixed (deg), speed found by bisection in [vMin,vMax]
   *   solve:'angle'  -> speed fixed (vMax*power), elevation found in [aMin,aMax]
   * zone: which contact heights allow it (overhead >1.9m, mid 0.9-1.9, low <0.9)
   * depth: default landing depth on the target half (fraction of half court from net)
   */
  var SHOTS = {
    SMASH:        { label: 'Smash',        solve: 'angle', v: 62, aMin: -32, aMax: 4,  zones: ['over'],              depth: 0.62, power: 1.0,  attack: true },
    JUMP_SMASH:   { label: 'Jump Smash',   solve: 'angle', v: 74, aMin: -36, aMax: 2,  zones: ['over'],              depth: 0.58, power: 1.0,  attack: true, jump: true },
    HALF_SMASH:   { label: 'Half Smash',   solve: 'angle', v: 40, aMin: -30, aMax: 8,  zones: ['over'],              depth: 0.45, power: 0.8,  attack: true },
    CLEAR:        { label: 'High Clear',   solve: 'speed', a: 36, vMin: 14, vMax: 72,  zones: ['over', 'mid'],       depth: 0.93 },
    ATTACK_CLEAR: { label: 'Attack Clear', solve: 'speed', a: 22, vMin: 16, vMax: 78,  zones: ['over'],              depth: 0.92 },
    DROP:         { label: 'Drop',         solve: 'speed', a: 6,  vMin: 5,  vMax: 22,  zones: ['over'],              depth: 0.30 },
    FAST_DROP:    { label: 'Fast Drop',    solve: 'speed', a: -4, vMin: 8,  vMax: 30,  zones: ['over'],              depth: 0.42 },
    SLICE_DROP:   { label: 'Slice Drop',   solve: 'speed', a: 2,  vMin: 6,  vMax: 26,  zones: ['over'],              depth: 0.33, slice: true },
    DRIVE:        { label: 'Drive',        solve: 'angle', v: 34, aMin: -6, aMax: 16,  zones: ['mid', 'over'],       depth: 0.66 },
    PUSH:         { label: 'Push',         solve: 'angle', v: 17, aMin: -8, aMax: 22,  zones: ['mid', 'low'],        depth: 0.55 },
    NET_SHOT:     { label: 'Net Shot',     solve: 'speed', a: 62, vMin: 2,  vMax: 10,  zones: ['low', 'mid'],        depth: 0.12 },
    NET_KILL:     { label: 'Net Kill',     solve: 'angle', v: 30, aMin: -40, aMax: 0,  zones: ['mid', 'over'],       depth: 0.40, attack: true, netOnly: true },
    LIFT:         { label: 'Lift',         solve: 'speed', a: 56, vMin: 10, vMax: 52,  zones: ['low', 'mid'],        depth: 0.92 },
    BLOCK:        { label: 'Block',        solve: 'speed', a: 22, vMin: 4,  vMax: 14,  zones: ['low', 'mid'],        depth: 0.20 },
    COUNTER_DRIVE:{ label: 'Counter Drive',solve: 'angle', v: 30, aMin: -4, aMax: 18,  zones: ['low', 'mid'],        depth: 0.70 },
    // services (contact must be below 1.15 m)
    SERVE_LOW:    { label: 'Low Serve',    solve: 'speed', a: 22, vMin: 3,  vMax: 14,  zones: ['serve'],             depth: 0.36, serve: true },
    SERVE_HIGH:   { label: 'High Serve',   solve: 'speed', a: 54, vMin: 12, vMax: 52,  zones: ['serve'],             depth: 0.95, serve: true },
    SERVE_FLICK:  { label: 'Flick Serve',  solve: 'speed', a: 30, vMin: 8,  vMax: 48,  zones: ['serve'],             depth: 0.86, serve: true },
    SERVE_BACKHAND:{label: 'Backhand Serve',solve: 'speed',a: 21, vMin: 3,  vMax: 14,  zones: ['serve'],             depth: 0.34, serve: true, backhand: true }
  };

  /** Contextual button -> concrete shot, based on contact height & court position. */
  function resolveShot(button, contactY, distToNet, opts) {
    opts = opts || {};
    var zone = contactY >= 1.9 ? 'over' : (contactY >= 0.9 ? 'mid' : 'low');
    var nearNet = distToNet < 2.3;
    switch (button) {
      case 'SMASH':
        if (zone === 'over') return opts.jumping ? 'JUMP_SMASH' : (opts.soft ? 'HALF_SMASH' : 'SMASH');
        if (nearNet && contactY > 1.45) return 'NET_KILL';
        if (zone === 'mid') return 'DRIVE';
        return 'LIFT';
      case 'CLEAR':
        if (zone === 'over') return opts.attack ? 'ATTACK_CLEAR' : 'CLEAR';
        return 'LIFT';
      case 'DROP':
        if (zone === 'over') return opts.fast ? 'FAST_DROP' : (opts.slice ? 'SLICE_DROP' : 'DROP');
        if (zone === 'mid') return nearNet ? 'NET_SHOT' : 'BLOCK';
        return 'NET_SHOT';
      case 'NET':
        if (nearNet && contactY > 1.5) return 'NET_KILL';
        if (zone === 'over') return 'DROP';
        return zone === 'mid' && !nearNet ? 'PUSH' : 'NET_SHOT';
      case 'DRIVE':
        if (zone === 'low') return 'COUNTER_DRIVE';
        if (nearNet && contactY > 1.5) return 'NET_KILL';
        return 'DRIVE';
      case 'LIFT':
        return zone === 'over' ? 'CLEAR' : 'LIFT';
      case 'BLOCK':
        return zone === 'over' ? 'DROP' : 'BLOCK';
      default:
        return SHOTS[button] ? button : 'CLEAR';
    }
  }

  function launchVector(speed, elevDeg, dirX, dirZ) {
    // dirX/dirZ: unit horizontal direction. Trig only here (setup), never inside step loop.
    var a = elevDeg * Math.PI / 180;
    var c = Math.cos(a), s = Math.sin(a);
    return [r3(speed * c * dirX), r3(speed * s), r3(speed * c * dirZ)];
  }

  function horizontalDir(p0, tx, tz) {
    var dx = tx - p0[0], dz = tz - p0[2];
    var d = Math.sqrt(dx * dx + dz * dz) || 1;
    return { x: dx / d, z: dz / d, dist: d };
  }

  function landingDistance(p0, v0, dir) {
    var r = simulateFlight(p0, v0, { maxSteps: SIM_HZ * 6 });
    // project landing on the shot direction (for monotonic bisection) — use floor or net position
    var dx = r.x - p0[0], dz = r.z - p0[2];
    return { d: dx * dir.x + dz * dir.z, r: r };
  }

  /**
   * Solve launch velocity for shotType from p0 towards target (tx,tz).
   * power in [0.5,1.1] scales fixed-speed shots. Returns {v0, result, clamped}.
   */
  function solveShot(shotType, p0, tx, tz, power, opts) {
    opts = opts || {};
    var spec = SHOTS[shotType] || SHOTS.CLEAR;
    var dir = horizontalDir(p0, tx, tz);
    var want = dir.dist;
    var lo, hi, mid, v0, ld, i, clamped = false;
    power = power == null ? 1 : power;
    if (spec.solve === 'speed') {
      var elev = spec.a + (opts.elevBias || 0);
      lo = spec.vMin; hi = spec.vMax;
      // distance increases with speed for fixed positive/near-flat elevation
      if (landingDistance(p0, launchVector(hi, elev, dir.x, dir.z), dir).d < want) { mid = hi; clamped = true; }
      else if (landingDistance(p0, launchVector(lo, elev, dir.x, dir.z), dir).d > want) { mid = lo; clamped = true; }
      else {
        for (i = 0; i < 22; i++) {
          mid = (lo + hi) / 2;
          ld = landingDistance(p0, launchVector(mid, elev, dir.x, dir.z), dir).d;
          if (ld < want) lo = mid; else hi = mid;
        }
        mid = (lo + hi) / 2;
      }
      v0 = launchVector(mid, elev, dir.x, dir.z);
    } else {
      var speed = spec.v * power;
      lo = spec.aMin; hi = spec.aMax;
      if (landingDistance(p0, launchVector(speed, hi, dir.x, dir.z), dir).d < want) { mid = hi; clamped = true; }
      else if (landingDistance(p0, launchVector(speed, lo, dir.x, dir.z), dir).d > want) { mid = lo; clamped = true; }
      else {
        for (i = 0; i < 22; i++) {
          mid = (lo + hi) / 2;
          ld = landingDistance(p0, launchVector(speed, mid, dir.x, dir.z), dir).d;
          if (ld < want) lo = mid; else hi = mid;
        }
        mid = (lo + hi) / 2;
      }
      v0 = launchVector(speed, mid, dir.x, dir.z);
      // A flat fast shot that can only clear the net by landing long: take pace off,
      // like a real player would, until the landing matches the intended depth.
      if (!opts.noPaceTrim && !spec.attack) {
        for (var trim = 0; trim < 6; trim++) {
          var chk = landingDistance(p0, v0, dir);
          if (chk.r.type !== 'floor' || chk.d <= want + 0.6) break;
          var r2 = solveShot(shotType, p0, tx, tz, power * 0.86, { elevBias: opts.elevBias, noPaceTrim: true });
          var chk2 = landingDistance(p0, r2.v0, dir);
          power *= 0.86;
          if (chk2.r.type === 'floor' && Math.abs(chk2.d - want) < Math.abs(chk.d - want)) v0 = r2.v0;
          if (spec.v * power < 8) break;
        }
      }
    }
    var res = simulateFlight(p0, v0);
    // Clean (well-timed) shots are allowed one automatic net-clearance correction;
    // poorly timed shots keep the error — the player has to earn the clearance.
    if (opts.assistClearance && res.type === 'net') {
      for (var k = 0; k < 6 && res.type === 'net'; k++) {
        var bumped = solveShot(shotType, p0, tx, tz, power, { elevBias: (opts.elevBias || 0) + 3 * (k + 1), assistClearance: false });
        v0 = bumped.v0; res = bumped.result;
      }
    }
    return { v0: v0, result: res, clamped: clamped, spec: spec };
  }

  /** Default target for a shot on the opponent half. aimX in [-1,1] (left..right from hitter's view), depthBias [-1,1] */
  function targetFor(shotType, hitterSide, aimX, depthBias, discipline, isServe, serveCourt) {
    var spec = SHOTS[shotType] || SHOTS.CLEAR;
    var oppSide = 1 - hitterSide;
    var s = sideSign(oppSide);
    var hw = halfWidth(discipline) - 0.22;
    var depth = spec.depth + (depthBias || 0) * 0.12;
    depth = Math.max(0.08, Math.min(0.975, depth));
    var z = s * (0.25 + depth * (COURT.HALF_LENGTH - 0.25));
    // aimX is from the hitter's perspective: hitter right = rightSign(hitterSide)
    var x = (aimX || 0) * hw * rightSign(hitterSide);
    if (isServe) {
      var back = discipline === 'doubles' ? COURT.DOUBLES_LONG_SERVICE : COURT.HALF_LENGTH;
      var minZ = COURT.SHORT_SERVICE + 0.25, maxZ = back - 0.25;
      var az = minZ + (maxZ - minZ) * Math.max(0, Math.min(1, (spec.depth - 0.3) / 0.68));
      z = s * az;
      var rx = rightSign(oppSide); // receiver right
      var hwS = halfWidth(discipline) - 0.3;
      var lane = 0.15 + 0.7 * (((aimX || 0) + 1) / 2); // 0.15..0.85 across the service court
      x = (serveCourt === 'R' ? 1 : -1) * rx * (lane * hwS);
    }
    return { x: x, z: z };
  }

  // ------------------------------------------------------------ rules
  var FORMATS = {
    LEGACY_21: { id: 'LEGACY_21', label: '3 × 21 (Legacy)', points: 21, cap: 30, interval: 11, decidingChangeEnds: 11, games: 3 },
    BWF_15:    { id: 'BWF_15',    label: '3 × 15 (BWF 2027)', points: 15, cap: 21, interval: 8,  decidingChangeEnds: 8,  games: 3 },
    QUICK_11:  { id: 'QUICK_11',  label: '1 × 11 (Quick casual)', points: 11, cap: 15, interval: 6, decidingChangeEnds: 6, games: 1 }
  };
  var BWF_15_EFFECTIVE = Date.UTC(2027, 0, 4); // Monday 4 January 2027

  /** Format for a sanctioned competition on a given date when the admin chose 'AUTO'. */
  function formatForDate(epochMs) {
    return (epochMs >= BWF_15_EFFECTIVE) ? 'BWF_15' : 'LEGACY_21';
  }

  /**
   * RulesEngine — the single source of truth for scoring, service and ends.
   * cfg: { format:'LEGACY_21'|'BWF_15'|'QUICK_11', discipline:'singles'|'doubles',
   *        firstServer: 0|1, players: [[a0,a1],[b0,b1]] (doubles ids) }
   */
  function RulesEngine(cfg) {
    cfg = cfg || {};
    var f = FORMATS[cfg.format] || FORMATS.LEGACY_21;
    this.format = f;
    this.discipline = cfg.discipline === 'doubles' ? 'doubles' : 'singles';
    this.gamesToWin = Math.ceil(f.games / 2);
    this.games = [];            // completed: {score:[a,b], winner}
    this.score = [0, 0];
    this.gameIndex = 0;
    this.server = cfg.firstServer === 1 ? 1 : 0;
    this.matchOver = false;
    this.winner = -1;
    this.intervalTaken = false;
    this.decidingEndsChanged = false;
    this.endsSwapped = false;   // false: side0 plays at the "near" end
    this.rallies = 0;
    // doubles positions: pos[side] = [idInRightCourt, idInLeftCourt]
    var pl = cfg.players || [[0, 1], [2, 3]];
    this.pos = [[pl[0][0], pl[0][1]], [pl[1][0], pl[1][1]]];
    this.serverId = this.pos[this.server][0];
    this.history = [];
  }

  RulesEngine.prototype.serveCourt = function () {
    // court (of the serving side) the server stands in
    return (this.score[this.server] % 2 === 0) ? 'R' : 'L';
  };
  RulesEngine.prototype.receiver = function () { return 1 - this.server; };
  RulesEngine.prototype.receiverId = function () {
    var c = this.serveCourt();
    var r = this.receiver();
    return this.discipline === 'doubles' ? this.pos[r][c === 'R' ? 0 : 1] : r;
  };
  RulesEngine.prototype.currentServerId = function () {
    return this.discipline === 'doubles' ? this.serverId : this.server;
  };
  /** court ('R'|'L') a given doubles player id currently stands in */
  RulesEngine.prototype.courtOf = function (id) {
    for (var s = 0; s < 2; s++) {
      if (this.pos[s][0] === id) return 'R';
      if (this.pos[s][1] === id) return 'L';
    }
    return 'R';
  };

  RulesEngine.prototype._gameWon = function (a, b) {
    var f = this.format;
    var hi = Math.max(a, b), lo = Math.min(a, b);
    if (hi >= f.cap) return true;
    return hi >= f.points && hi - lo >= 2;
  };

  /**
   * Award a rally. Returns an event describing everything the presentation layer needs.
   */
  RulesEngine.prototype.awardRally = function (winSide, reason) {
    if (this.matchOver) return { ignored: true };
    if (winSide !== 0 && winSide !== 1) throw new Error('bad side');
    var ev = { winSide: winSide, reason: reason || 'RALLY', serviceOver: false, gameWon: false, matchWon: false,
      interval: false, changeEnds: false, prevServer: this.server, prevScore: [this.score[0], this.score[1]] };
    this.rallies++;
    this.score[winSide]++;
    if (winSide === this.server) {
      // serving side scores: in doubles the server swaps court with partner and keeps serving
      if (this.discipline === 'doubles') {
        var p = this.pos[winSide];
        this.pos[winSide] = [p[1], p[0]];
      }
    } else {
      ev.serviceOver = true;
      this.server = winSide;
      if (this.discipline === 'doubles') {
        var court = this.score[winSide] % 2 === 0 ? 0 : 1;
        this.serverId = this.pos[winSide][court];
      }
    }
    var a = this.score[0], b = this.score[1];
    var f = this.format;
    if (this._gameWon(a, b)) {
      ev.gameWon = true;
      this.games.push({ score: [a, b], winner: winSide });
      var won = this.games.filter(function (g) { return g.winner === winSide; }).length;
      if (won >= this.gamesToWin) {
        ev.matchWon = true; this.matchOver = true; this.winner = winSide;
      } else {
        // next game: winner serves first, change ends
        this.gameIndex++;
        this.score = [0, 0];
        this.server = winSide;
        if (this.discipline === 'doubles') this.serverId = this.pos[winSide][0];
        this.intervalTaken = false;
        this.decidingEndsChanged = false;
        this.endsSwapped = !this.endsSwapped;
        ev.changeEnds = true;
        ev.betweenGames = true;
      }
    } else {
      var lead = Math.max(a, b);
      if (!this.intervalTaken && lead === f.interval && f.games > 1) {
        ev.interval = true; this.intervalTaken = true;
      }
      var deciding = this.gameIndex === f.games - 1 && f.games > 1;
      if (deciding && !this.decidingEndsChanged && lead === f.decidingChangeEnds) {
        ev.changeEnds = true; this.decidingEndsChanged = true; this.endsSwapped = !this.endsSwapped;
      }
    }
    ev.score = [this.score[0], this.score[1]];
    ev.server = this.server;
    ev.serverId = this.currentServerId();
    ev.games = this.games.map(function (g) { return { score: g.score.slice(), winner: g.winner }; });
    this.history.push({ w: winSide, r: reason || 'RALLY' });
    return ev;
  };

  RulesEngine.prototype.gamesWon = function (side) {
    return this.games.filter(function (g) { return g.winner === side; }).length;
  };

  RulesEngine.prototype.snapshot = function () {
    return {
      f: this.format.id, d: this.discipline, s: this.score.slice(), g: this.games.map(function (x) { return [x.score[0], x.score[1], x.winner]; }),
      sv: this.server, sid: this.serverId, pos: [this.pos[0].slice(), this.pos[1].slice()], gi: this.gameIndex,
      it: this.intervalTaken, de: this.decidingEndsChanged, es: this.endsSwapped, mo: this.matchOver, w: this.winner, r: this.rallies
    };
  };
  RulesEngine.fromSnapshot = function (snap) {
    var e = new RulesEngine({ format: snap.f, discipline: snap.d });
    e.score = snap.s.slice(); e.games = snap.g.map(function (x) { return { score: [x[0], x[1]], winner: x[2] }; });
    e.server = snap.sv; e.serverId = snap.sid; e.pos = [snap.pos[0].slice(), snap.pos[1].slice()]; e.gameIndex = snap.gi;
    e.intervalTaken = snap.it; e.decidingEndsChanged = snap.de; e.endsSwapped = snap.es; e.matchOver = snap.mo; e.winner = snap.w; e.rallies = snap.r;
    return e;
  };
  /** Rebuild a match purely from the list of rally winners — used to verify any claimed score. */
  RulesEngine.replay = function (cfg, winners) {
    var e = new RulesEngine(cfg);
    for (var i = 0; i < winners.length; i++) e.awardRally(winners[i], 'REPLAY');
    return e;
  };

  // ---------------------------------------------------- rally adjudication
  /**
   * Given the final flight of a rally (from hitterSide) decide who wins it.
   * flight: result of simulateFlight. serveInfo: {isServe, receiverSide, court} when the shot is a serve.
   */
  function adjudicate(flight, hitterSide, discipline, serveInfo) {
    var target = 1 - hitterSide;
    if (flight.type === 'ceiling') return { winSide: target, reason: 'CEILING' };
    if (flight.type === 'net') return { winSide: target, reason: serveInfo && serveInfo.isServe ? 'SERVE_NET' : 'NET' };
    if (flight.type === 'timeout') return { winSide: target, reason: 'FAULT' };
    var landedSide = flight.z >= 0 ? 0 : 1;
    if (landedSide === hitterSide) return { winSide: target, reason: 'NOT_OVER' };
    if (serveInfo && serveInfo.isServe) {
      if (!isInServiceCourt(flight.x, flight.z, serveInfo.receiverSide, serveInfo.court, discipline)) {
        return { winSide: target, reason: 'SERVE_OUT' };
      }
      return { winSide: hitterSide, reason: 'ACE' };
    }
    if (!isInCourt(flight.x, flight.z, target, discipline)) return { winSide: target, reason: 'OUT' };
    return { winSide: hitterSide, reason: 'WINNER' };
  }

  // ------------------------------------------------- online event validation
  var LIMITS = { MAX_REACH: 1.45, MAX_RUN_SPEED: 7.2, MAX_CONTACT_Y: 3.6, MIN_CONTACT_Y: 0.03, SERVE_MAX_CONTACT_Y: 1.15 };

  function shuttleSpeedLimit(shotType) {
    var s = SHOTS[shotType];
    if (!s) return 0;
    return (s.solve === 'angle' ? s.v * 1.1 : s.vMax) * 1.08 + 0.5;
  }

  /**
   * Validate one hit against the previous trajectory.
   * prev: { p0, v0, side } of the shot being returned (null for the serve)
   * hit:  { n, shot, v0:[...], side, hp:[x,z], p0? (serve only) }
   */
  function validateHit(prev, hit, ctx) {
    ctx = ctx || {};
    var spec = SHOTS[hit.shot];
    if (!spec) return { ok: false, why: 'unknown shot' };
    var v = hit.v0, sp = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    if (!(sp > 0) || sp > shuttleSpeedLimit(hit.shot)) return { ok: false, why: 'speed ' + sp.toFixed(1) };
    var sideDir = -sideSign(hit.side); // must travel towards opponent
    if (v[2] * sideDir <= 0) return { ok: false, why: 'direction' };
    var p;
    if (!prev) {
      if (!spec.serve) return { ok: false, why: 'first shot must be serve' };
      p = hit.p0;
      if (!p || p[1] > LIMITS.SERVE_MAX_CONTACT_Y + 1e-6) return { ok: false, why: 'serve above 1.15m' };
      if (p[2] * sideSign(hit.side) < COURT.SHORT_SERVICE - 0.05) return { ok: false, why: 'serve in front of short line' };
    } else {
      if (prev.side === hit.side) return { ok: false, why: 'double hit' };
      var fl = simulateFlight(prev.p0, prev.v0);
      if (hit.n < 1 || hit.n > fl.n) return { ok: false, why: 'hit after shuttle landed' };
      var st = stateAtStep(prev.p0, prev.v0, hit.n);
      if (st.pz * sideSign(hit.side) < -0.02) return { ok: false, why: 'contact on wrong side of net' };
      if (st.py < LIMITS.MIN_CONTACT_Y || st.py > LIMITS.MAX_CONTACT_Y) return { ok: false, why: 'contact height' };
      p = [st.px, st.py, st.pz];
      if (hit.hp) {
        var dx = hit.hp[0] - p[0], dz = hit.hp[1] - p[2];
        if (Math.sqrt(dx * dx + dz * dz) > LIMITS.MAX_REACH + (spec.jump ? 0.3 : 0)) return { ok: false, why: 'out of reach' };
      }
      if (spec.serve) return { ok: false, why: 'serve mid rally' };
      if (spec.netOnly && Math.abs(p[2]) > 2.6) return { ok: false, why: 'net kill from rear' };
    }
    return { ok: true, p0: [p[0], p[1], p[2]] };
  }

  /** Deterministic PRNG (mulberry32) for AI variety / practice seeds. */
  function rng(seed) {
    var a = seed >>> 0;
    return function () {
      a = (a + 0x6D2B79F5) >>> 0;
      var t = a;
      t = Math.imul(t ^ (t >>> 15), t | 1);
      t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }

  /**
   * Full-match verification used by the Cloud Function and by every online client:
   * replays every rally's shots, checks each hit, adjudicates the end of each rally,
   * and rebuilds the score from scratch. Client-claimed scores are never trusted.
   * log: { cfg:{format,discipline,firstServer}, rallies:[ { shots:[hit...], end:{winSide,reason} } ] }
   */
  function verifyMatch(log) {
    var eng = new RulesEngine(log.cfg);
    var problems = [];
    for (var i = 0; i < log.rallies.length; i++) {
      var R = log.rallies[i];
      var shots = R.shots || [];
      var prev = null, servedCourt = eng.serveCourt(), serverSide = eng.server;
      for (var k = 0; k < shots.length; k++) {
        var h = shots[k];
        if (k === 0 && h.side !== serverSide) problems.push({ rally: i, shot: k, why: 'wrong server' });
        var vr = validateHit(prev, h);
        if (!vr.ok) { problems.push({ rally: i, shot: k, why: vr.why }); break; }
        prev = { p0: vr.p0, v0: h.v0, side: h.side, serve: k === 0 };
      }
      var expected = null;
      if (prev) {
        var fl = simulateFlight(prev.p0, prev.v0);
        expected = adjudicate(fl, prev.side, eng.discipline, prev.serve ? { isServe: true, receiverSide: 1 - prev.side, court: servedCourt } : null);
      }
      var claimed = R.end || {};
      var winSide = claimed.winSide;
      if (expected && R.end && R.end.reason !== 'BODY' && R.end.reason !== 'FORFEIT' && expected.winSide !== claimed.winSide) {
        problems.push({ rally: i, why: 'rally result mismatch', expected: expected.winSide, claimed: claimed.winSide });
        winSide = expected.winSide;
      }
      if (winSide !== 0 && winSide !== 1) { problems.push({ rally: i, why: 'no winner' }); continue; }
      eng.awardRally(winSide, (expected && expected.reason) || claimed.reason);
      if (eng.matchOver) break;
    }
    return { ok: problems.length === 0, problems: problems, engine: eng, snapshot: eng.snapshot(), winner: eng.winner, matchOver: eng.matchOver };
  }

  return {
    VERSION: '1.0.0',
    COURT: COURT, AERO: AERO, SIM_HZ: SIM_HZ, SIM_DT: SIM_DT, SHOTS: SHOTS, FORMATS: FORMATS, LIMITS: LIMITS,
    BWF_15_EFFECTIVE: BWF_15_EFFECTIVE,
    halfWidth: halfWidth, netHeightAt: netHeightAt, sideSign: sideSign, rightSign: rightSign,
    isInCourt: isInCourt, isInServiceCourt: isInServiceCourt,
    makeShuttle: makeShuttle, stepShuttle: stepShuttle, simulateFlight: simulateFlight, stateAtStep: stateAtStep,
    solveShot: solveShot, resolveShot: resolveShot, targetFor: targetFor, launchVector: launchVector,
    RulesEngine: RulesEngine, formatForDate: formatForDate, adjudicate: adjudicate,
    validateHit: validateHit, verifyMatch: verifyMatch, shuttleSpeedLimit: shuttleSpeedLimit, rng: rng, r3: r3
  };
});
