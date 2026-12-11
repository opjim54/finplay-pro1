/*
 * FinPlay Badminton Pro — contact planner (shared by humans & bots) and the AI brain.
 *
 * Fair-play principle: bots use exactly the same movement limits, reach, swing windup,
 * contact-quality function and shuttle physics as human players. Difficulty changes only
 * reaction time, anticipation, positioning, timing accuracy and decision quality.
 */
(function (root, factory) {
  if (typeof module === 'object' && module.exports) module.exports = factory(require('./bm_core.js'));
  else { var m = factory(root.BMCore); root.BMPlan = m.BMPlan; root.BMAI = m.BMAI; }
})(typeof self !== 'undefined' ? self : this, function (BMCore) {
  'use strict';
  var C = BMCore.COURT, HZ = BMCore.SIM_HZ;

  var MOVE = {
    MAX_SPEED: 6.0,      // m/s, responsive court footwork
    ACCEL: 20,           // m/s^2, snappy direction changes
    REACH: 1.18,         // generous standing arm + racket reach
    LUNGE_REACH: 1.62,   // extended lunge reach
    REACH_TOP: 2.82,     // standing overhead contact height
    JUMP_EXTRA: 0.60,
    MIN_Y: 0.08
  };

  var SWING = {
    // windup time before contact (seconds) per family
    over: 0.26, jump: 0.36, side: 0.17, under: 0.20, net: 0.14, serve: 0.42
  };

  function familyFor(shot, contactY) {
    var s = BMCore.SHOTS[shot];
    if (!s) return 'side';
    if (s.serve) return 'serve';
    if (s.jump) return 'jump';
    if (shot === 'NET_KILL' || shot === 'NET_SHOT') return 'net';
    if (contactY >= 1.9) return 'over';
    if (contactY >= 0.9) return 'side';
    return 'under';
  }

  /** Max travel distance from rest-ish in time t with accel/vmax (+ current speed towards target). */
  function reachableDistance(t, speedFactor, v0toward) {
    var vmax = MOVE.MAX_SPEED * speedFactor, a = MOVE.ACCEL;
    var v0 = Math.max(0, Math.min(vmax, v0toward || 0));
    var tAcc = (vmax - v0) / a;
    if (t <= tAcc) return v0 * t + 0.5 * a * t * t;
    return v0 * tAcc + 0.5 * a * tAcc * tAcc + vmax * (t - tAcc);
  }

  // ------------------------------------------------------------------ planner
  var BMPlan = {
    MOVE: MOVE, SWING: SWING, familyFor: familyFor, reachableDistance: reachableDistance,

    /** Precompute every 240 Hz sample of a flight once per shot (cheap, ~2k samples max). */
    buildPath: function (p0, v0) {
      // record every 240 Hz sample, including net-cord handling, in one pass
      var fl = BMCore.simulateFlight(p0, v0, { record: true, recordEvery: 1 });
      var n = fl.n;
      var pts = new Float32Array((n + 1) * 3);
      pts[0] = p0[0]; pts[1] = p0[1]; pts[2] = p0[2];
      var rec = fl.path || [];
      for (var i = 1; i <= n && i - 1 < rec.length; i++) {
        pts[i * 3] = rec[i - 1][0]; pts[i * 3 + 1] = rec[i - 1][1]; pts[i * 3 + 2] = rec[i - 1][2];
      }
      pts[n * 3] = fl.x; pts[n * 3 + 1] = Math.max(0, fl.y); pts[n * 3 + 2] = fl.z;
      fl.path = null;
      return { p0: p0, v0: v0, end: fl, steps: n, pts: pts };
    },

    at: function (path, n) {
      n = Math.max(0, Math.min(path.steps, n | 0));
      return [path.pts[n * 3], path.pts[n * 3 + 1], path.pts[n * 3 + 2]];
    },

    /**
     * Find the best contact step for `player` on `path` from `nowStep`.
     * prefer: 'high' | 'early' | 'low' | 'auto'
     * Returns null when the shuttle cannot be reached even with a lunge.
     */
    planContact: function (path, player, nowStep, prefer, opts) {
      opts = opts || {};
      var ss = BMCore.sideSign(player.side);
      var speedF = player.speedFactor || 1;
      var minLead = Math.round((opts.minLead != null ? opts.minLead : 0.08) * HZ);
      var canJump = !!opts.canJump;
      var best = null, bestScore = -1e9, lungeBest = null, lungeScore = -1e9;
      var top = MOVE.REACH_TOP + (canJump ? MOVE.JUMP_EXTRA : 0);
      for (var n = nowStep + minLead; n < path.steps; n += 2) {
        var x = path.pts[n * 3], y = path.pts[n * 3 + 1], z = path.pts[n * 3 + 2];
        if (z * ss < 0.15) continue;                 // not on our side yet
        if (y < MOVE.MIN_Y || y > top) continue;
        if (Math.abs(x) > 3.9 || z * ss > 7.6) continue;
        var t = (n - nowStep) / HZ;
        var dx = x - player.x, dz = z - player.z;
        var d = Math.sqrt(dx * dx + dz * dz);
        var vToward = d > 1e-3 ? ((player.vx || 0) * dx + (player.vz || 0) * dz) / d : 0;
        var can = reachableDistance(Math.max(0, t - (opts.reaction || 0)), speedF, vToward);
        var need = Math.max(0, d - MOVE.REACH);
        var needL = Math.max(0, d - MOVE.LUNGE_REACH);
        var sc;
        switch (prefer) {
          case 'high': sc = y * 3 - t * 0.4 - (y > MOVE.REACH_TOP ? 0.8 : 0); break;
          case 'early': sc = -t * 4 + Math.min(y, 1.8); break;
          case 'low': sc = -Math.abs(y - 0.9) * 2 - t * 0.5; break;
          default: sc = Math.min(y, 2.6) * 1.5 - t * 0.8;
        }
        if (need <= can) {
          var slack = can - need;
          sc += Math.min(slack, 1.2) * 0.8; // prefer comfortable contacts
          if (sc > bestScore) { bestScore = sc; best = { n: n, p: [x, y, z], t: t, d: d, lunge: false, jump: y > MOVE.REACH_TOP }; }
        } else if (needL <= can) {
          sc -= 3;
          if (sc > lungeScore) { lungeScore = sc; lungeBest = { n: n, p: [x, y, z], t: t, d: d, lunge: true, jump: false }; }
        }
      }
      var pick = best || lungeBest;
      if (pick) {
        // where the body should stand at contact: on the line from shuttle towards player, at reach
        var px = pick.p[0], pz = pick.p[2];
        var ddx = player.x - px, ddz = player.z - pz, dd = Math.sqrt(ddx * ddx + ddz * ddz);
        var r = pick.lunge ? MOVE.LUNGE_REACH * 0.92 : MOVE.REACH * 0.7;
        if (dd < 1e-3) { ddx = 0; ddz = ss; dd = 1; }
        pick.stance = { x: px + ddx / dd * r, z: pz + ddz / dd * r };
        // never stand on the wrong side of the net
        if (pick.stance.z * ss < 0.3) pick.stance.z = 0.3 * ss;
      }
      return pick;
    },

    /**
     * Contact quality 0..1 — identical for humans and bots.
     * timingErr: |press time - ideal press time| (s) ; late: compressed swing (s short of windup)
     */
    quality: function (q) {
      var timing = 1 - Math.max(0, (q.timingErr || 0) - 0.14) / 0.52;
      timing = Math.max(0.55, Math.min(1, timing));
      var late = q.late > 0 ? Math.max(0.50, 1 - q.late / 0.28) : 1;
      var reach = q.lunge ? 0.78 : (1 - Math.max(0, (q.reachDist || 0) - 0.85) * 0.22);
      var spec = BMCore.SHOTS[q.shot] || {};
      var h = 1;
      if (spec.attack && !spec.netOnly) h = Math.max(0.65, Math.min(1, (q.contactY - 1.55) / 0.9));
      if (q.shot === 'NET_SHOT') h = Math.max(0.72, 1 - Math.max(0, 1.4 - q.contactY) * 0.2);
      if (q.shot === 'NET_KILL') h = q.contactY > 1.45 ? 1 : 0.65;
      var balance = 1;
      if (spec.attack && q.backpedal > 1.8) balance = 0.9;
      var v = timing * late * reach * h * balance * (q.skill || 1);
      return Math.max(0.40, Math.min(1, v));
    }
  };

  // ------------------------------------------------------------------ AI brain
  var LEVELS = [
    // reaction(s), speedF, timingSigma(s), aimError(m), anticipation(0..1), smartness(0..1), name
    { name: 'Beginner',     reaction: 0.58, speed: 0.56, tSigma: 0.24, aimErr: 1.35, anticipate: 0.0,  smart: 0.10, jump: false },
    { name: 'Easy',         reaction: 0.44, speed: 0.68, tSigma: 0.17, aimErr: 1.05, anticipate: 0.12, smart: 0.28, jump: false },
    { name: 'Medium',       reaction: 0.30, speed: 0.80, tSigma: 0.10, aimErr: 0.75, anticipate: 0.32, smart: 0.52, jump: false },
    { name: 'Hard',         reaction: 0.20, speed: 0.90, tSigma: 0.06, aimErr: 0.50, anticipate: 0.58, smart: 0.76, jump: true },
    { name: 'Professional', reaction: 0.12, speed: 0.98, tSigma: 0.035, aimErr: 0.32, anticipate: 0.85, smart: 0.93, jump: true }
  ];

  function BMAI(level, seed) {
    this.level = Math.max(0, Math.min(4, level | 0));
    this.p = LEVELS[this.level];
    this.rand = BMCore.rng(seed || 12345);
    this.state = 'idle';
    this.plan = null;
    this.reactAt = 0;
    this.pressAt = 0;
    this.button = null;
    this.aim = { x: 0, depth: 0 };
    this.recentShots = [];
    this.pathId = -1;
    this.serveAt = 0;
  }
  BMAI.LEVELS = LEVELS;

  BMAI.prototype.gauss = function () {
    var u = 0, v = 0;
    while (u === 0) u = this.rand();
    while (v === 0) v = this.rand();
    return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v);
  };

  /** Home / base position given match situation (singles centre, doubles formations). */
  BMAI.prototype.basePosition = function (me, ctx) {
    var ss = BMCore.sideSign(me.side);
    if (ctx.discipline !== 'doubles' || !ctx.partner) {
      // singles: slightly behind mid-court, shading towards the opponent's likely angle
      var shade = 0;
      if (ctx.lastShotFrom && ctx.lastShotFrom.side !== me.side) shade = -ctx.lastShotFrom.x * 0.15;
      return { x: shade, z: ss * 3.55 };
    }
    // doubles: attack -> front/back, defence -> side by side
    var attacking = ctx.teamAttacking === me.side;
    var iAmFront = me.x * 0 + Math.abs(me.z) < Math.abs(ctx.partner.z);
    if (attacking) return iAmFront ? { x: 0, z: ss * 2.1 } : { x: 0, z: ss * 4.7 };
    var left = (me.x * BMCore.rightSign(me.side)) < (ctx.partner.x * BMCore.rightSign(me.side));
    return { x: BMCore.rightSign(me.side) * (left ? -1.45 : 1.45), z: ss * 3.7 };
  };

  /** Choose a shot button + aim for a planned contact. */
  BMAI.prototype.chooseShot = function (me, plan, ctx) {
    var y = plan.p[1], distNet = Math.abs(plan.p[2]);
    var opp = ctx.opponents[0];
    var oppDepth = opp ? Math.abs(opp.z) / C.HALF_LENGTH : 0.5;
    var smart = this.p.smart;
    var cands = [];
    function add(btn, w) { cands.push({ b: btn, w: Math.max(0.01, w) }); }
    if (y >= 1.9) {
      var deep = distNet > 5.3;
      add('SMASH', (deep ? 0.6 : 1.35) + (y > 2.4 ? 0.4 : 0) + smart * 0.4);
      add('DROP', 0.7 + oppDepth * 0.9 * smart + (deep ? 0.3 : 0));
      add('CLEAR', 0.6 + (1 - oppDepth) * 1.2 * smart + (deep ? 0.4 : 0));
    } else if (y >= 0.9) {
      if (distNet < 2.3 && y > 1.5) add('SMASH', 1.6 + smart); // becomes net kill
      add('DRIVE', 0.9);
      add('NET', distNet < 2.6 ? 0.8 + oppDepth * smart : 0.35);
      add('CLEAR', 0.7 + (1 - oppDepth) * smart);
    } else {
      add('NET', distNet < 2.5 ? 0.9 + oppDepth * 1.1 * smart : 0.3);
      add('CLEAR', 1.0 + (ctx.underPressure ? 0.6 : 0));      // lift
      add('DRIVE', ctx.underPressure ? 0.7 : 0.3);            // counter drive
      add('DROP', distNet < 3.2 ? 0.5 : 0.15);                // block
    }
    // anti-repetition
    var recent = this.recentShots;
    for (var i = 0; i < cands.length; i++) {
      var reps = 0;
      for (var k = 0; k < recent.length; k++) if (recent[k] === cands[i].b) reps++;
      cands[i].w *= Math.pow(0.62, reps);
    }
    // smarter bots take the best option more often; weaker ones sample widely
    cands.sort(function (a, b) { return b.w - a.w; });
    var pick;
    if (this.rand() < smart * 0.7) pick = cands[0];
    else {
      var tot = 0; for (i = 0; i < cands.length; i++) tot += cands[i].w;
      var r = this.rand() * tot; pick = cands[cands.length - 1];
      for (i = 0; i < cands.length; i++) { r -= cands[i].w; if (r <= 0) { pick = cands[i]; break; } }
    }
    this.recentShots.push(pick.b); if (this.recentShots.length > 3) this.recentShots.shift();

    // placement: away from the opponent, from the hitter's own perspective
    var rs = BMCore.rightSign(me.side);
    var oppRel = opp ? (opp.x * rs) / 3 : 0;   // + = opponent is on hitter's right
    var aimX = -Math.sign(oppRel || (this.rand() - 0.5)) * (0.45 + this.rand() * 0.5);
    if (this.rand() > 0.55 + smart * 0.3) aimX = (this.rand() * 2 - 1); // variety
    var depth = 0;
    if (pick.b === 'CLEAR') depth = 0.4;
    if (pick.b === 'DROP' || pick.b === 'NET') depth = -0.3 * smart;
    return { button: pick.b, aim: { x: aimX, depth: depth } };
  };

  BMAI.prototype.chooseServe = function (me, ctx) {
    var r = this.rand();
    var btn;
    if (ctx.discipline === 'doubles') btn = r < 0.68 ? 'SERVE_LOW' : (r < 0.86 ? 'SERVE_BACKHAND' : 'SERVE_FLICK');
    else btn = r < 0.55 ? 'SERVE_HIGH' : (r < 0.85 ? 'SERVE_LOW' : 'SERVE_FLICK');
    return { button: btn, aim: { x: this.rand() * 2 - 1, depth: 0 } };
  };

  /**
   * Called every frame. ctx: { now(sec), nowStep, path (current flight or null), pathId, flightSide,
   *   discipline, partner, opponents[], teamResponsible(me)->bool, isMyServe, serveReadyAt }
   * Returns { move:{x,z} target or null, press:{button,aim}|null }
   */
  BMAI.prototype.update = function (me, ctx) {
    var out = { move: null, press: null };
    // ---- serving
    if (ctx.isMyServe) {
      if (this.serveAt === 0) this.serveAt = ctx.now + 0.9 + this.rand() * 0.9;
      if (ctx.now >= this.serveAt) {
        this.serveAt = 0;
        out.press = this.chooseServe(me, ctx);
      }
      return out;
    }
    this.serveAt = 0;

    var incoming = ctx.path && ctx.flightSide !== me.side && !ctx.flightDone;
    if (!incoming) {
      this.state = 'recover';
      this.plan = null;
      out.move = this.basePosition(me, ctx);
      return out;
    }

    // new shot coming: schedule reaction
    if (this.pathId !== ctx.pathId) {
      this.pathId = ctx.pathId;
      this.state = 'react';
      var ant = this.p.anticipate * (0.75 + this.rand() * 0.5);
      this.reactAt = ctx.now + this.p.reaction * (1 - ant * 0.45) + Math.abs(this.gauss()) * 0.03;
      this.plan = null;
      this.choice = null;
      this.pressAt = 0;
      this.lastIdeal = 0;
    }
    if (ctx.teamResponsible && !ctx.teamResponsible(me)) {
      // partner takes it — cover the open space
      out.move = this.basePosition(me, ctx);
      return out;
    }
    if (this.state === 'react') {
      // before reacting, drift a little towards base (realistic split step hold)
      if (ctx.now < this.reactAt) { out.move = null; return out; }
      this.state = 'chase';
    }
    if (this.state === 'chase') {
      // re-plan each frame with honest movement limits
      var prefer = 'auto';
      var y0 = null;
      var plan = BMPlan.planContact(ctx.path, me, ctx.nowStep, prefer, { canJump: this.p.jump, minLead: 0.12 });
      if (!plan) { out.move = { x: BMPlan.at(ctx.path, ctx.path.steps)[0], z: BMPlan.at(ctx.path, ctx.path.steps)[2] }; return out; }
      if (!this.choice) {
        this.choice = this.chooseShot(me, plan, ctx);
        // shot preference shapes contact height choice next frames
        this.prefer = (this.choice.button === 'SMASH' || this.choice.button === 'CLEAR' || this.choice.button === 'DROP') ? 'high'
          : (this.choice.button === 'NET' ? 'early' : 'auto');
      }
      plan = BMPlan.planContact(ctx.path, me, ctx.nowStep, this.prefer, { canJump: this.p.jump, minLead: 0.12 }) || plan;
      this.plan = plan;
      out.move = plan.stance;
      var fam = familyFor(this.choice.button === 'SMASH' && plan.p[1] > 2.6 && this.p.jump ? 'JUMP_SMASH' : 'SMASH', plan.p[1]);
      var windup = SWING[fam] || 0.22;
      var idealPress = ctx.now + plan.t - windup;
      if (!this.pressAt) this.pressAt = idealPress + this.gauss() * this.p.tSigma;
      // keep the error but follow re-planned timing
      var err = this.pressAt - (this.lastIdeal || idealPress);
      this.lastIdeal = idealPress;
      this.pressAt = idealPress + err;
      if (ctx.now >= this.pressAt) {
        this.state = 'armed';
        this.pressAt = 0; this.lastIdeal = 0;
        var aim = this.choice.aim;
        var e = this.p.aimErr;
        out.press = { button: this.choice.button, aim: { x: aim.x + this.gauss() * e * 0.35, depth: aim.depth + this.gauss() * e * 0.25 }, prefer: this.prefer, jump: this.p.jump && plan.p[1] > 2.55 };
      }
      return out;
    }
    if (this.state === 'armed') {
      out.move = this.plan ? this.plan.stance : null;
      return out;
    }
    return out;
  };

  return { BMPlan: BMPlan, BMAI: BMAI };
});
