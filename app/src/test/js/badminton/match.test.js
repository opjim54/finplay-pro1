// FynPlay Badminton Pro — full-match simulation, AI difficulty and verification tests.
// Run: node --test app/src/test/js/badminton/
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const ASSETS = path.join(__dirname, '../../../main/assets/badminton/js');
const C = require(path.join(ASSETS, 'bm_core.js'));
const Match = require(path.join(ASSETS, 'bm_match.js'));

function simulate(opts) {
  const players = opts.discipline === 'doubles'
    ? [{ id: 0, side: 0, kind: 'ai', level: opts.a }, { id: 1, side: 0, kind: 'ai', level: opts.a }, { id: 2, side: 1, kind: 'ai', level: opts.b }, { id: 3, side: 1, kind: 'ai', level: opts.b }]
    : [{ id: 0, side: 0, kind: 'ai', level: opts.a }, { id: 1, side: 1, kind: 'ai', level: opts.b }];
  const m = new Match({ discipline: opts.discipline || 'singles', format: opts.format || 'BWF_15', players, seed: opts.seed || 1, shortBreaks: true, bodyHits: opts.bodyHits !== false });
  const rallies = [];
  let t = 0, hits = 0;
  while (m.phase !== 'matchOver' && t < 4000) {
    m.update(1 / 60); t += 1 / 60;
    for (const e of m.drainEvents()) {
      if (e.type === 'hit') hits++;
      if (e.type === 'point') rallies.push({ shots: JSON.parse(JSON.stringify(e.point.shots)), end: { winSide: e.point.winSide, reason: e.point.reason } });
    }
  }
  return { m, rallies, t, hits };
}

test('AI vs AI singles match completes with legal BWF 3x15 scores', () => {
  const { m, t } = simulate({ a: 2, b: 2, seed: 11 });
  assert.equal(m.phase, 'matchOver', 'finished in ' + t.toFixed(0) + 's');
  const r = m.rules;
  assert.ok(r.games.length >= 2 && r.games.length <= 3);
  for (const g of r.games) {
    const hi = Math.max(...g.score), lo = Math.min(...g.score);
    assert.ok(hi === 21 || (hi >= 15 && hi - lo >= 2) || (hi === 21 && lo === 20), 'legal game score ' + g.score);
  }
});

test('higher difficulty wins clearly (no cheating needed — same physics & limits)', () => {
  let proWins = 0;
  for (let s = 1; s <= 3; s++) {
    const { m } = simulate({ a: 4, b: 0, seed: s * 7, format: 'QUICK_11' });
    if (m.rules.winner === 0) proWins++;
  }
  assert.equal(proWins, 3);
});

test('rallies are real: multi-shot exchanges with varied strokes', () => {
  const { rallies, hits } = simulate({ a: 3, b: 3, seed: 5, format: 'QUICK_11' });
  const longest = Math.max(...rallies.map((r) => r.shots.length));
  const kinds = new Set();
  rallies.forEach((r) => r.shots.forEach((s) => kinds.add(s.shot)));
  assert.ok(longest >= 6, 'longest rally ' + longest);
  assert.ok(kinds.size >= 7, 'stroke variety ' + [...kinds].join(','));
  assert.ok(hits > rallies.length * 2);
});

test('doubles match completes with doubles service rotation', () => {
  const { m } = simulate({ discipline: 'doubles', a: 3, b: 3, seed: 9, format: 'QUICK_11' });
  assert.equal(m.phase, 'matchOver');
  assert.equal(m.rules.discipline, 'doubles');
});

test('server verification replays a real match log and agrees with the result', () => {
  const { m, rallies } = simulate({ a: 3, b: 2, seed: 21, format: 'QUICK_11', bodyHits: false });
  const v = C.verifyMatch({ cfg: { format: 'QUICK_11', discipline: 'singles', firstServer: 0 }, rallies });
  assert.equal(v.problems.length, 0, JSON.stringify(v.problems.slice(0, 3)));
  assert.equal(v.winner, m.rules.winner);
  assert.deepEqual(v.snapshot.g, m.rules.snapshot().g);
});

test('a tampered hit (impossible smash speed) is caught by verification', () => {
  const { rallies } = simulate({ a: 3, b: 3, seed: 4, format: 'QUICK_11', bodyHits: false });
  const r = rallies.find((x) => x.shots.length >= 3);
  r.shots[2].v0 = [0, -5, r.shots[2].side === 0 ? -160 : 160];
  const v = C.verifyMatch({ cfg: { format: 'QUICK_11', discipline: 'singles', firstServer: 0 }, rallies });
  assert.equal(v.ok, false);
});

test('Cloud Function uses an identical copy of the deterministic core', () => {
  const a = fs.readFileSync(path.join(ASSETS, 'bm_core.js'), 'utf8');
  const b = fs.readFileSync(path.join(__dirname, '../../../../../functions/badminton/bm_core.js'), 'utf8');
  assert.equal(a, b, 'run: cp app/src/main/assets/badminton/js/bm_core.js functions/badminton/bm_core.js');
});

test('remote hit replay is bit-identical on the receiving device', () => {
  const players = [{ id: 0, side: 0, kind: 'ai', level: 3 }, { id: 1, side: 1, kind: 'remote' }];
  const A = new Match({ discipline: 'singles', format: 'QUICK_11', players, seed: 3, online: true, introSeconds: 0.01 });
  const B = new Match({ discipline: 'singles', format: 'QUICK_11', players: [{ id: 0, side: 0, kind: 'remote' }, { id: 1, side: 1, kind: 'ai', level: 3 }], seed: 9, online: true, introSeconds: 0.01 });
  let sent = null;
  A.onLocalHit = (evt) => { sent = sent || evt; };
  for (let i = 0; i < 600 && !sent; i++) A.update(1 / 60);
  assert.ok(sent, 'A served');
  for (let i = 0; i < 5; i++) B.update(1 / 60);
  B.applyRemoteHit(JSON.parse(JSON.stringify(sent)), 0);
  assert.equal(A.flight.path.steps, B.flight.path.steps);
  assert.equal(A.flight.path.end.x, B.flight.path.end.x);
  assert.equal(A.flight.path.end.z, B.flight.path.end.z);
});
