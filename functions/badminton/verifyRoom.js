'use strict';

/**
 * FynPlay Badminton Pro — server-side verification of online matches.
 *
 * Every room update carries one discrete event (serve/hit or rally verdict). When a rally
 * verdict arrives, this function replays that rally's shots with the SAME deterministic
 * engine the clients use (badminton/bm_core.js), validates every hit (reach, timing,
 * speed, serve height, side) and re-adjudicates the landing. Results are written to
 * `badminton_match_audit/{roomCode}` (read-only for clients). When the room finishes, the
 * verified winner is computed by replaying the verified rally history — client-claimed
 * scores are never trusted.
 *
 * Wallet settlement in FynPlay currently happens in the client; settlement code (or an
 * admin review) should require `verified === true` on the audit document before paying
 * prizes for online badminton matches.
 */
const BM = require('./bm_core.js');

const AUDIT_COLLECTION = 'badminton_match_audit';

function sideOfIndex(i, discipline) {
  return discipline === 'doubles' ? i % 2 : (i === 0 ? 0 : 1);
}

function parsePayload(raw) {
  try {
    const s = JSON.parse(raw || '{}');
    if (!s || s.v !== 1) return null;
    if (typeof s.hist === 'string') s.hist = s.hist.split('').map(Number);
    return s;
  } catch (e) {
    return null;
  }
}

/**
 * Pure verification of one rally verdict. Returns {ok, expected, problems}.
 * engineBefore: RulesEngine state BEFORE this rally (to know server & service court).
 */
function verifyRally(engineBefore, shots, claimed) {
  const problems = [];
  let prev = null;
  const serveCourt = engineBefore.serveCourt();
  const serverSide = engineBefore.server;
  for (let k = 0; k < shots.length; k++) {
    const h = shots[k];
    if (k === 0 && h.side !== serverSide) problems.push({ shot: k, why: 'wrong server' });
    const v = BM.validateHit(prev, h);
    if (!v.ok) { problems.push({ shot: k, why: v.why }); break; }
    prev = { p0: v.p0, v0: h.v0, side: h.side, serve: k === 0 };
  }
  let expected = null;
  if (prev && problems.length === 0) {
    const fl = BM.simulateFlight(prev.p0, prev.v0);
    expected = BM.adjudicate(fl, prev.side, engineBefore.discipline,
      prev.serve ? { isServe: true, receiverSide: 1 - prev.side, court: serveCourt } : null);
    if (claimed && claimed.w !== expected.winSide && claimed.r !== 'FORFEIT') {
      problems.push({ why: 'verdict mismatch', expected: expected.winSide, claimed: claimed.w });
    }
  }
  return { ok: problems.length === 0, expected, problems };
}

function idsFor(discipline) {
  return discipline === 'doubles' ? [[0, 2], [1, 3]] : [[0, 0], [1, 1]];
}

/**
 * Handle one room update. `db` is an admin Firestore instance.
 * Exported separately so it can be unit-tested without the Functions runtime.
 */
async function handleRoomUpdate(db, roomCode, after, FieldValue) {
  if (!after || (after.gameType !== 'BADMINTON' && after.gameType !== 'BADMINTON_DOUBLES')) return null;
  const s = parsePayload(after.statePayload);
  const auditRef = db.collection(AUDIT_COLLECTION).doc(roomCode);
  const discipline = after.gameType === 'BADMINTON_DOUBLES' ? 'doubles' : 'singles';

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(auditRef);
    const audit = snap.exists ? snap.data() : {
      roomCode, gameType: after.gameType, memberUids: after.memberUids || [], format: (s && s.cfg && s.cfg.f) || 'LEGACY_21',
      discipline, verifiedRallies: {}, problems: [], processedSeqs: [], verified: null, verifiedWinnerUid: '',
      createdAt: FieldValue.serverTimestamp(),
    };
    audit.memberUids = after.memberUids || audit.memberUids;
    if (s && s.cfg && BM.FORMATS[s.cfg.f] && Object.keys(audit.verifiedRallies).length === 0) audit.format = s.cfg.f;

    const last = s && s.last;
    if (s && last && last.k === 'end' && audit.processedSeqs.indexOf(s.seq) < 0) {
      const hist = Array.isArray(s.hist) ? s.hist : [];
      const idx = typeof last.i === 'number' ? last.i : hist.length - 1;
      // engine state before this rally = replay of the (claimed) history up to idx
      const before = BM.RulesEngine.replay({ format: audit.format, discipline, firstServer: 0, players: idsFor(discipline) }, hist.slice(0, idx));
      const res = verifyRally(before, Array.isArray(s.shots) ? s.shots : [], last);
      if (res.expected) audit.verifiedRallies[String(idx)] = res.expected.winSide;
      if (!res.ok) audit.problems.push({ rally: idx, seq: s.seq, by: s.by || '', issues: res.problems.slice(0, 5) });
      audit.processedSeqs.push(s.seq);
      if (audit.processedSeqs.length > 400) audit.processedSeqs = audit.processedSeqs.slice(-400);
      if (audit.problems.length > 60) audit.problems = audit.problems.slice(-60);
    }

    if (after.status === 'FINISHED' && s) {
      const hist = Array.isArray(s.hist) ? s.hist : [];
      let unverified = 0;
      const winners = hist.map((w, i) => {
        const v = audit.verifiedRallies[String(i)];
        if (v === undefined) { unverified++; return w; }
        if (v !== w) audit.problems.push({ rally: i, issues: [{ why: 'history disagrees with verified verdict' }] });
        return v;
      });
      const eng = BM.RulesEngine.replay({ format: audit.format, discipline, firstServer: 0, players: idsFor(discipline) }, winners);
      const members = after.memberUids || [];
      let verifiedWinnerUid = '';
      if (eng.matchOver) {
        const i = members.findIndex((_, k) => sideOfIndex(k, discipline) === eng.winner);
        verifiedWinnerUid = i >= 0 ? members[i] : '';
      }
      const claimedIdx = members.indexOf(after.winnerUid || '');
      const claimedSide = claimedIdx >= 0 ? sideOfIndex(claimedIdx, discipline) : -1;
      audit.verifiedWinnerUid = verifiedWinnerUid;
      audit.unverifiedRallies = unverified;
      audit.verified = eng.matchOver && audit.problems.length === 0 && unverified === 0 && claimedSide === eng.winner;
      audit.finalScore = eng.games.map((g) => g.score);
    }
    audit.updatedAt = FieldValue.serverTimestamp();
    tx.set(auditRef, audit);
    return audit;
  });
}

module.exports = { handleRoomUpdate, verifyRally, parsePayload, AUDIT_COLLECTION };
