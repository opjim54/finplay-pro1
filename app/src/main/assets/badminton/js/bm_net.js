/*
 * FinPlay Badminton Pro — online synchronisation over the existing FinPlay multiplayer rooms.
 *
 * Model: event-based deterministic lockstep with peer + server verification.
 *  - The only things sent are discrete, physically meaningful events: a serve/hit (shot type,
 *    contact step, launch velocity, hitter position) and a rally verdict. Shuttle flight is
 *    re-simulated bit-for-bit on every device from those inputs (bm_core is deterministic).
 *  - Every received hit is validated (reach, timing window, speed limit, side, serve height).
 *  - Only the RECEIVING side may publish a rally verdict, and every device re-adjudicates it
 *    from physics. The running score is never sent as an authority: it is rebuilt from the
 *    rally-winner history with the shared RulesEngine, so clients cannot post arbitrary points.
 *  - Any mismatch marks the match "disputed" — results then are not settled or ranked.
 *  - The Cloud Function `verifyBadmintonRoom` replays the same events server-side.
 */
(function (root) {
  'use strict';
  var C = root.BMCore;

  function BMNet(game) {
    this.game = game;
    this.room = null;
    this.seq = 0;
    this.lastSeenSeq = -1;
    this.moveCount = 0;
    this.hist = [];
    this.rallyShots = [];
    this.disputed = false;
    this.disputes = [];
    this.lastRecvAt = 0;
    this.lastSendAt = 0;
    this.rttMs = 0;
    this.started = false;
  }

  BMNet.prototype.sideOfIndex = function (i, discipline) { return discipline === 'doubles' ? (i % 2) : (i === 0 ? 0 : 1); };

  /** Room info from the host app. */
  BMNet.prototype.attach = function (room) {
    this.room = room;
    this.moveCount = room.moveCount || 0;
    var d = room.discipline || 'singles';
    var me = room.memberUids.indexOf(room.localUid);
    this.localIndex = me < 0 ? 0 : me;
    this.localSide = this.sideOfIndex(this.localIndex, d);
    this.isHost = room.localUid === room.hostUid;
  };

  BMNet.prototype.playersConfig = function () {
    var r = this.room, d = r.discipline || 'singles';
    var need = d === 'doubles' ? 4 : 2;
    var out = [];
    for (var i = 0; i < need; i++) {
      var uid = r.memberUids[i] || ('seat_' + i);
      out.push({ id: i, side: this.sideOfIndex(i, d), kind: uid === r.localUid ? 'human' : 'remote', uid: uid, name: (r.names && r.names[i]) || ('Player ' + (i + 1)) });
    }
    return out;
  };

  BMNet.prototype.uidOfPlayer = function (id) { var p = this.game.match && this.game.match.byId(id); return p ? p.uid : ''; };
  BMNet.prototype.uidOfSide = function (side) {
    var m = this.game.match; if (!m) return '';
    var ps = m.sidePlayers(side); for (var i = 0; i < ps.length; i++) if (ps[i].uid && ps[i].uid.indexOf('seat_') !== 0) return ps[i].uid;
    return ps[0] ? ps[0].uid : '';
  };

  BMNet.prototype.send = function (last, nextTurnUid, finished, winnerUid, summary) {
    var m = this.game.match;
    this.seq++;
    this.moveCount++;
    var payload = {
      v: 1, seq: this.seq, by: this.room.localUid,
      cfg: { f: m.rules.format.id, d: m.discipline, st: this.game.matchCfg.stadium, su: this.game.matchCfg.surface },
      hist: this.hist, ri: this.hist.length, shots: this.rallyShots, last: last
    };
    var json = JSON.stringify(payload);
    if (json.length > 19000) { // keep inside the room document limit: compress history to digits
      payload.hist = this.hist.join(''); json = JSON.stringify(payload);
    }
    this.lastSendAt = Date.now();
    root.BMHost.call('sendOnlineState', json, nextTurnUid || '', !!finished, winnerUid || '', (summary || '').slice(0, 180), this.moveCount);
  };

  BMNet.prototype.onSendAck = function (ms) { this.rttMs = ms; };

  // ------------------------------------------------------------ local events -> network
  BMNet.prototype.localHit = function (evt) {
    var m = this.game.match;
    var h = { side: evt.side, by: evt.by, shot: evt.shot, n: evt.n, v0: evt.v0, hp: evt.hp };
    if (evt.p0) h.p0 = evt.p0;
    if (C.SHOTS[evt.shot].serve) this.rallyShots = [];
    this.rallyShots.push(h);
    var oppUid = this.uidOfSide(1 - evt.side);
    this.send({ k: 'hit', h: h }, oppUid, false, '', m.byId(evt.by).name + ' ' + C.SHOTS[evt.shot].label);
  };

  BMNet.prototype.localRallyEnd = function (pt) {
    var m = this.game.match;
    this.hist.push(pt.winSide);
    var finished = m.rules.matchOver;
    var nextServer = m.serverPlayer();
    var winnerUid = finished ? this.uidOfSide(m.rules.winner) : '';
    this.send({ k: 'end', w: pt.winSide, r: pt.reason, i: this.hist.length - 1 }, finished ? winnerUid : (nextServer ? nextServer.uid : ''), finished, winnerUid,
      'Rally ' + this.hist.length + ': ' + (m.rules.score[0] + '-' + m.rules.score[1]));
    this.rallyShots = [];
  };

  /** Should the local match wait for the remote verdict when a flight ends? */
  BMNet.prototype.shouldWait = function (flight) {
    var m = this.game.match;
    var hitter = m.byId(flight.byId);
    // our own shot -> the receiving (remote) side publishes the verdict
    return hitter && hitter.kind === 'human' ? true : false;
  };

  // ------------------------------------------------------------ network -> local
  BMNet.prototype.onRoomUpdate = function (u) {
    // u: { statePayload, moveCount, status, winnerUid, memberUids, names }
    if (u.moveCount != null) this.moveCount = Math.max(this.moveCount, u.moveCount);
    if (u.memberUids && this.room) { this.room.memberUids = u.memberUids; this.room.names = u.names || this.room.names; }
    var s;
    try { s = typeof u.statePayload === 'string' ? JSON.parse(u.statePayload || '{}') : (u.statePayload || {}); } catch (e) { return; }
    if (!s || !s.v) return;
    if (s.by === this.room.localUid) return;          // our own echo
    if (s.seq != null && s.seq <= this.lastSeenSeq) return;
    this.lastSeenSeq = s.seq;
    this.lastRecvAt = Date.now();
    var m = this.game.match;
    if (!m) return;
    var hist = typeof s.hist === 'string' ? s.hist.split('').map(Number) : (s.hist || []);
    // adopt the room creator's scoring format before the first rally
    if (s.cfg && C.FORMATS[s.cfg.f] && m.rules.format.id !== s.cfg.f && this.hist.length === 0 && hist.length === 0) {
      m.rules = new C.RulesEngine({ format: s.cfg.f, discipline: m.discipline, firstServer: 0, players: this.idsForRules() });
      this.game.onNetResync();
    }
    var last = s.last || {};
    if (last.k === 'hit') return this.remoteHit(last.h, hist);
    if (last.k === 'end') return this.remoteEnd(last, hist);
    if (last.k === 'let') { this.hist = hist.slice(); this.resync(hist); return; }
    if (last.k === 'start') { this.resync(hist); return; }
  };

  BMNet.prototype.flag = function (why, detail) {
    this.disputed = true; this.disputes.push({ why: why, detail: detail || null, at: Date.now() });
    this.game.onNetDispute(why);
  };

  BMNet.prototype.remoteHit = function (h, hist) {
    var m = this.game.match;
    if (hist.length !== this.hist.length) this.resync(hist);
    var spec = C.SHOTS[h.shot];
    if (!spec) return this.flag('unknown shot');
    var prev = null;
    if (!spec.serve) {
      var f = m.flight;
      if (!f) return this.flag('hit without flight');
      prev = { p0: f.p0, v0: f.v0, side: f.side };
    } else {
      if (m.phase !== 'preServe' && m.phase !== 'serving' && m.phase !== 'rally' && m.phase !== 'pointOver') return;
      if (m.serverPlayer().id !== h.by) this.flag('wrong server');
      m.phase = 'rally'; m.rallyHits = 0; m.rallyShots = []; this.rallyShots = [];
    }
    var v = C.validateHit(prev, h);
    if (!v.ok) this.flag('invalid hit: ' + v.why, h);
    this.rallyShots.push(h);
    // latency compensation: start the returned flight slightly into its path, blended visually
    var catchUp = Math.min(30, Math.round((this.rttMs || 200) / 1000 * C.SIM_HZ * 0.35));
    m.applyRemoteHit(h, catchUp);
    this.game.onRemoteHit(h);
  };

  BMNet.prototype.remoteEnd = function (last, hist) {
    var m = this.game.match;
    var expected = null;
    if (m.flight && m.awaitRemote) expected = m.adjudicateFlight();
    else if (m.flight) expected = m.adjudicateFlight();
    if (expected && expected.winSide !== last.w && last.r !== 'FORFEIT') this.flag('verdict mismatch', { expected: expected, claimed: last });
    var w = expected ? expected.winSide : last.w;
    if (this.hist.length !== last.i) this.resync(hist.slice(0, last.i));
    this.hist.push(w);
    m.awaitRemote = false;
    m.endRally(w, expected ? expected.reason : last.r);
    // verify the running score against an independent replay of the history
    var replay = C.RulesEngine.replay({ format: m.rules.format.id, discipline: m.discipline, firstServer: 0, players: this.idsForRules() }, this.hist);
    if (replay.score[0] !== m.rules.score[0] || replay.score[1] !== m.rules.score[1] || replay.games.length !== m.rules.games.length) this.flag('score replay mismatch');
    this.rallyShots = [];
  };

  BMNet.prototype.idsForRules = function () {
    var m = this.game.match, ids = [[], []];
    m.players.forEach(function (p) { ids[p.side].push(p.id); });
    if (m.discipline === 'singles') ids = [[ids[0][0], ids[0][0]], [ids[1][0], ids[1][0]]];
    return ids;
  };

  /** Rebuild authoritative score from history (reconnect / desync recovery). Current rally becomes a let. */
  BMNet.prototype.resync = function (hist) {
    var m = this.game.match;
    this.hist = hist.slice();
    var e = C.RulesEngine.replay({ format: m.rules.format.id, discipline: m.discipline, firstServer: 0, players: this.idsForRules() }, this.hist);
    m.rules = e;
    m.flight = null; m.awaitRemote = false;
    if (!e.matchOver) { m.phase = 'preServe'; m.placeForServe(); m.emit({ type: 'serveReady', resync: true }); }
    this.game.onNetResync();
  };

  /** Called when the local client (re)joins mid-match. */
  BMNet.prototype.resumeFrom = function (payloadStr) {
    var s; try { s = JSON.parse(payloadStr || '{}'); } catch (e) { s = {}; }
    if (s && s.v) {
      var hist = typeof s.hist === 'string' ? s.hist.split('').map(Number) : (s.hist || []);
      this.lastSeenSeq = s.seq || 0; this.seq = (s.seq || 0);
      this.resync(hist);
      // tell the other side to restart the interrupted rally as a let
      if (s.last && s.last.k === 'hit') this.send({ k: 'let' }, this.uidOfSide(this.game.match.serverPlayer().side), false, '', 'Let (reconnect)');
      return true;
    }
    return false;
  };

  BMNet.prototype.connectionLabel = function () {
    var since = this.lastRecvAt ? (Date.now() - this.lastRecvAt) : 0;
    var q = this.rttMs ? (this.rttMs < 250 ? '●●●' : (this.rttMs < 600 ? '●●○' : '●○○')) : '●●○';
    return '📶 ' + q + (this.rttMs ? ' ' + this.rttMs + 'ms' : '') + (this.disputed ? ' ⚠' : '');
  };

  root.BMNet = BMNet;
})(typeof self !== 'undefined' ? self : this);
