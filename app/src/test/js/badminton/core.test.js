// FynPlay Badminton Pro — core rules / physics tests.
// Run: node --test app/src/test/js/badminton/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const C = require('../../../main/assets/badminton/js/bm_core.js');

function play(engine, seq) { const out = []; for (const w of seq) out.push(engine.awardRally(w)); return out; }
function repeat(w, n) { return Array(n).fill(w); }

// ------------------------------------------------------------ court
test('court geometry matches BWF dimensions', () => {
  assert.equal(C.COURT.LENGTH, 13.40);
  assert.equal(C.COURT.DOUBLES_WIDTH, 6.10);
  assert.equal(C.COURT.SINGLES_WIDTH, 5.18);
  assert.ok(Math.abs(C.netHeightAt(0) - 1.524) < 1e-9);
  assert.ok(Math.abs(C.netHeightAt(3.05) - 1.55) < 1e-9);
  assert.ok(Math.abs(C.netHeightAt(-3.05) - 1.55) < 1e-9);
});

test('in/out uses singles vs doubles sidelines', () => {
  assert.equal(C.isInCourt(2.8, -3, 1, 'singles'), false);
  assert.equal(C.isInCourt(2.8, -3, 1, 'doubles'), true);
  assert.equal(C.isInCourt(0, -6.71, 1, 'doubles'), false);
  assert.equal(C.isInCourt(0, -6.70, 1, 'doubles'), true); // line is in
  assert.equal(C.isInCourt(0, 3, 1, 'singles'), false);  // wrong half
});

test('service courts: singles long & narrow, doubles short & wide', () => {
  // receiver side 1 faces +Z, its right is -X
  assert.equal(C.isInServiceCourt(-1, -6.5, 1, 'R', 'singles'), true);
  assert.equal(C.isInServiceCourt(-1, -6.5, 1, 'R', 'doubles'), false); // beyond doubles long service line
  assert.equal(C.isInServiceCourt(-2.9, -3, 1, 'R', 'singles'), false);
  assert.equal(C.isInServiceCourt(-2.9, -3, 1, 'R', 'doubles'), true);
  assert.equal(C.isInServiceCourt(-1, -1.5, 1, 'R', 'singles'), false);  // short of short service line
  assert.equal(C.isInServiceCourt(1, -3, 1, 'R', 'singles'), false);     // left court
  assert.equal(C.isInServiceCourt(1, -3, 1, 'L', 'singles'), true);
  // side 0 faces -Z, right is +X
  assert.equal(C.isInServiceCourt(1, 3, 0, 'R', 'singles'), true);
});

// ------------------------------------------------------------ rules 3x21
test('3x21: game to 21, needs 2 clear, cap at 30', () => {
  const e = new C.RulesEngine({ format: 'LEGACY_21' });
  play(e, repeat(0, 20)); play(e, repeat(1, 20));
  assert.deepEqual(e.score, [20, 20]);
  let ev = e.awardRally(0);
  assert.equal(ev.gameWon, false); // 21-20
  ev = e.awardRally(1); // 21-21
  assert.equal(ev.gameWon, false);
  for (let i = 0; i < 8; i++) { e.awardRally(0); e.awardRally(1); } // 29-29
  assert.deepEqual(e.score, [29, 29]);
  ev = e.awardRally(1);
  assert.equal(ev.gameWon, true, '30th point wins at 29-all');
  assert.deepEqual(ev.games[0].score, [29, 30]);
});

test('3x21: interval at 11, deciding game change of ends at 11', () => {
  const e = new C.RulesEngine({ format: 'LEGACY_21' });
  const evs = play(e, repeat(0, 11));
  assert.equal(evs[10].interval, true);
  assert.equal(evs.filter(x => x.interval).length, 1);
  play(e, repeat(0, 10)); // game 1 to side 0, 21-0
  assert.equal(e.games.length, 1);
  assert.equal(e.endsSwapped, true);
  play(e, repeat(1, 21)); // game 2 to side 1
  assert.equal(e.endsSwapped, false);
  assert.equal(e.gameIndex, 2);
  const g3 = play(e, repeat(1, 11));
  assert.equal(g3[10].changeEnds, true);
  assert.equal(g3[10].interval, true);
  assert.equal(e.endsSwapped, true);
  const fin = play(e, repeat(1, 10));
  assert.equal(fin[9].matchWon, true);
  assert.equal(e.winner, 1);
});

// ------------------------------------------------------------ rules 3x15
test('BWF 3x15: game to 15, 2-point lead from 14-all, cap 21, interval at 8', () => {
  const e = new C.RulesEngine({ format: 'BWF_15' });
  const first = play(e, repeat(0, 8));
  assert.equal(first[7].interval, true);
  play(e, repeat(0, 6)); play(e, repeat(1, 14)); // 14-14
  assert.deepEqual(e.score, [14, 14]);
  assert.equal(e.awardRally(0).gameWon, false); // 15-14
  assert.equal(e.awardRally(1).gameWon, false); // 15-15
  for (let i = 0; i < 5; i++) { e.awardRally(0); e.awardRally(1); }
  assert.deepEqual(e.score, [20, 20]);
  const ev = e.awardRally(0);
  assert.equal(ev.gameWon, true, 'at 20-all the next point wins (cap 21)');
  assert.deepEqual(ev.games[0].score, [21, 20]);
});

test('BWF 3x15: deciding game changes ends at 8 and winner of game serves first', () => {
  const e = new C.RulesEngine({ format: 'BWF_15', firstServer: 0 });
  play(e, repeat(1, 15));
  assert.equal(e.server, 1, 'game winner serves first');
  play(e, repeat(0, 15));
  assert.equal(e.server, 0);
  const g3 = play(e, repeat(0, 8));
  assert.equal(g3[7].changeEnds, true);
  assert.equal(g3.filter(x => x.changeEnds).length, 1);
});

test('formatForDate switches to BWF 3x15 on 4 Jan 2027', () => {
  assert.equal(C.formatForDate(Date.UTC(2027, 0, 3, 23, 59)), 'LEGACY_21');
  assert.equal(C.formatForDate(Date.UTC(2027, 0, 4)), 'BWF_15');
  assert.equal(C.formatForDate(Date.UTC(2026, 11, 3)), 'LEGACY_21');
});

// ------------------------------------------------------------ service
test('singles: serve court follows server score parity', () => {
  const e = new C.RulesEngine({ format: 'LEGACY_21', firstServer: 0 });
  assert.equal(e.serveCourt(), 'R');
  e.awardRally(0); assert.equal(e.serveCourt(), 'L');
  e.awardRally(1); // service over, side 1 has 1 -> left
  assert.equal(e.server, 1); assert.equal(e.serveCourt(), 'L');
  e.awardRally(1); assert.equal(e.serveCourt(), 'R');
});

test('doubles: server swaps court on winning, receivers stay, service over picks player by parity', () => {
  const e = new C.RulesEngine({ format: 'LEGACY_21', discipline: 'doubles', firstServer: 0, players: [[10, 11], [20, 21]] });
  assert.equal(e.currentServerId(), 10);
  assert.equal(e.receiverId(), 20); // diagonal right court
  e.awardRally(0); // 1-0, 10 moves to left court and keeps serving
  assert.equal(e.currentServerId(), 10);
  assert.equal(e.courtOf(10), 'L');
  assert.equal(e.courtOf(11), 'R');
  assert.equal(e.receiverId(), 21); // receiver in left court
  e.awardRally(1); // 1-1 service over -> side 1 odd score -> player in LEFT court serves (21)
  assert.equal(e.server, 1);
  assert.equal(e.currentServerId(), 21);
  assert.equal(e.courtOf(20), 'R', 'receiving side did not move');
  e.awardRally(1); // 1-2 -> 21 swaps to right court
  assert.equal(e.currentServerId(), 21);
  assert.equal(e.courtOf(21), 'R');
  e.awardRally(0); // 2-2 -> side 0 even -> right court player = 11
  assert.equal(e.currentServerId(), 11);
});

test('replay rebuilds identical snapshot', () => {
  const r = C.rng(42);
  const winners = []; for (let i = 0; i < 70; i++) winners.push(r() < 0.55 ? 0 : 1);
  const a = C.RulesEngine.replay({ format: 'BWF_15', discipline: 'doubles' }, winners);
  const b = C.RulesEngine.fromSnapshot(JSON.parse(JSON.stringify(a.snapshot())));
  assert.deepEqual(a.snapshot(), b.snapshot());
});

// ------------------------------------------------------------ physics
test('terminal velocity ~6.7 m/s and strong velocity-dependent deceleration', () => {
  assert.ok(Math.abs(C.AERO.TERMINAL - 6.7) < 0.15);
  const s = C.makeShuttle([0, 30, 0], [0, 0, 0]);
  for (let i = 0; i < 240 * 4; i++) C.stepShuttle(s);
  assert.ok(Math.abs(-s.vy - C.AERO.TERMINAL) < 0.05);
  // smash keeps < 35% of its speed after ~8 m
  const sm = C.makeShuttle([0, 2.6, 5], C.launchVector(70, -10, 0, -1));
  while (sm.pz > -3) C.stepShuttle(sm);
  const sp = Math.hypot(sm.vx, sm.vy, sm.vz);
  assert.ok(sp < 70 * 0.35, 'speed after 8m = ' + sp);
});

test('shuttle is not a tennis ball: drag shortens range drastically', () => {
  // vacuum range of 30 m/s at 45deg ~ 92 m; shuttle should land within ~14 m
  const fl = C.simulateFlight([0, 1, 6], C.launchVector(30, 45, 0, -1));
  assert.equal(fl.type, 'floor');
  assert.ok(6 - fl.z < 14, 'range ' + (6 - fl.z));
});

test('no tunneling: 120 m/s flat shot into the net is caught by swept collision', () => {
  const fl = C.simulateFlight([0, 1.0, 1.0], [0, 0, -120]);
  assert.equal(fl.type, 'net');
});

test('determinism: identical inputs give bit-identical flights', () => {
  const v = C.launchVector(55.123, -7.5, 0.3, -0.954);
  const a = C.simulateFlight([0.2, 2.5, 5.1], v);
  const b = C.simulateFlight([0.2, 2.5, 5.1], v);
  assert.deepEqual([a.n, a.x, a.z], [b.n, b.x, b.z]);
});

test('every stroke type has a distinct trajectory signature', () => {
  const rear = [0.3, 2.6, 5.2];
  const sig = {};
  for (const shot of ['SMASH', 'JUMP_SMASH', 'HALF_SMASH', 'CLEAR', 'ATTACK_CLEAR', 'DROP', 'FAST_DROP']) {
    const t = C.targetFor(shot, 0, 0, 0, 'singles');
    const r = C.solveShot(shot, rear, t.x, t.z, 1, { assistClearance: true });
    assert.equal(r.result.type, 'floor', shot + ' should clear the net');
    assert.ok(C.isInCourt(r.result.x, r.result.z, 1, 'singles'), shot + ' lands in');
    sig[shot] = { t: r.result.n / 240, v: Math.hypot(...r.v0), z: r.result.z };
  }
  assert.ok(sig.JUMP_SMASH.v > sig.SMASH.v && sig.SMASH.v > sig.HALF_SMASH.v);
  assert.ok(sig.SMASH.t < 0.8 && sig.CLEAR.t > 1.6, 'smash fast, clear slow');
  assert.ok(sig.DROP.z > -2.6, 'drop lands in the front court');
  assert.ok(sig.CLEAR.z < -5.5, 'clear lands deep');
  assert.ok(sig.ATTACK_CLEAR.t < sig.CLEAR.t, 'attacking clear is flatter/faster');
});

test('serves land in the correct service court', () => {
  const p = [0.4, 1.05, 2.3]; // side 0 server in right court (+x)
  for (const shot of ['SERVE_LOW', 'SERVE_HIGH', 'SERVE_FLICK', 'SERVE_BACKHAND']) {
    for (const disc of ['singles', 'doubles']) {
      const t = C.targetFor(shot, 0, 0, 0, disc, true, 'R');
      const r = C.solveShot(shot, p, t.x, t.z, 1, { assistClearance: true });
      const adj = C.adjudicate(r.result, 0, disc, { isServe: true, receiverSide: 1, court: 'R' });
      assert.equal(adj.reason, 'ACE', shot + ' ' + disc + ' -> ' + JSON.stringify([r.result.x, r.result.z]));
    }
  }
});

test('adjudication: out, net, not over, winner', () => {
  assert.equal(C.adjudicate({ type: 'floor', x: 0, z: -7 }, 0, 'singles').reason, 'OUT');
  assert.equal(C.adjudicate({ type: 'floor', x: 0, z: -3 }, 0, 'singles').reason, 'WINNER');
  assert.equal(C.adjudicate({ type: 'floor', x: 0, z: 3 }, 0, 'singles').reason, 'NOT_OVER');
  assert.equal(C.adjudicate({ type: 'net', x: 0, z: 0.02 }, 0, 'singles').winSide, 1);
  assert.equal(C.adjudicate({ type: 'floor', x: 2.8, z: -3 }, 0, 'singles').reason, 'OUT');
  assert.equal(C.adjudicate({ type: 'floor', x: 2.8, z: -3 }, 0, 'doubles').reason, 'WINNER');
});

// ------------------------------------------------------------ validation
function serveHit(side, court) {
  const rs = C.rightSign(side), ss = C.sideSign(side);
  const p0 = [(court === 'R' ? 1 : -1) * rs * 0.5, 1.0, ss * 2.3];
  const t = C.targetFor('SERVE_HIGH', side, 0, 0, 'singles', true, court);
  const r = C.solveShot('SERVE_HIGH', p0, t.x, t.z, 1, { assistClearance: true });
  return { side, shot: 'SERVE_HIGH', p0, v0: r.v0, n: 0 };
}

test('validator accepts a legal return and rejects impossible ones', () => {
  const s = serveHit(0, 'R');
  assert.ok(C.validateHit(null, s).ok);
  const fl = C.simulateFlight(s.p0, s.v0);
  const n = fl.n - 60; // a quarter second before landing
  const st = C.stateAtStep(s.p0, s.v0, n);
  const t = C.targetFor('CLEAR', 1, 0, 0, 'singles');
  const r = C.solveShot('CLEAR', [st.px, st.py, st.pz], t.x, t.z, 1, {});
  const ret = { side: 1, shot: 'CLEAR', n, v0: r.v0, hp: [st.px, st.pz] };
  assert.ok(C.validateHit({ p0: s.p0, v0: s.v0, side: 0 }, ret).ok);
  // hitting after it landed
  assert.equal(C.validateHit({ p0: s.p0, v0: s.v0, side: 0 }, Object.assign({}, ret, { n: fl.n + 5 })).ok, false);
  // 200 m/s "smash"
  assert.equal(C.validateHit({ p0: s.p0, v0: s.v0, side: 0 }, Object.assign({}, ret, { shot: 'SMASH', v0: [0, -20, 198] })).ok, false);
  // player 4 m away from the shuttle
  assert.equal(C.validateHit({ p0: s.p0, v0: s.v0, side: 0 }, Object.assign({}, ret, { hp: [st.px + 4, st.pz] })).ok, false);
  // serve above 1.15m
  assert.equal(C.validateHit(null, Object.assign({}, s, { p0: [0.5, 1.4, 2.3] })).ok, false);
});

test('verifyMatch rebuilds score and overrides a false rally claim', () => {
  const s = serveHit(0, 'R');
  const fl = C.simulateFlight(s.p0, s.v0);
  const truth = C.adjudicate(fl, 0, 'singles', { isServe: true, receiverSide: 1, court: 'R' });
  assert.equal(truth.winSide, 0);
  const log = { cfg: { format: 'BWF_15', discipline: 'singles', firstServer: 0 },
    rallies: [{ shots: [s], end: { winSide: 1, reason: 'OUT' } }] }; // receiver lies
  const v = C.verifyMatch(log);
  assert.equal(v.ok, false);
  assert.deepEqual(v.snapshot.s, [1, 0], 'verified score follows physics, not the claim');
});
