/*
 * FinPlay Badminton Pro — world builder: regulation court, net, equipment models,
 * five distinct stadium environments, instanced crowd, scoreboards and lighting.
 * Everything is generated procedurally (original geometry & canvas textures).
 */
(function (root) {
  'use strict';
  var THREE = root.THREE;
  var C = root.BMCore.COURT;

  // ---------------------------------------------------------------- helpers
  function canvas(w, h) { var c = document.createElement('canvas'); c.width = w; c.height = h; return c; }
  function tex(c, opts) {
    var t = new THREE.CanvasTexture(c);
    t.encoding = THREE.sRGBEncoding;
    t.anisotropy = (opts && opts.aniso) || 4;
    if (opts && opts.repeat) { t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(opts.repeat[0], opts.repeat[1]); }
    return t;
  }
  // r128 + sRGB output: author colours in sRGB and convert to linear so they don't wash out.
  function lin(c) { return new THREE.Color(c).convertSRGBToLinear(); }
  function std(color, rough, metal, extra) {
    var m = new THREE.MeshStandardMaterial(Object.assign({ roughness: rough == null ? 0.7 : rough, metalness: metal || 0 }, extra || {}));
    m.color.copy(lin(color));
    if (extra && extra.emissive != null && typeof extra.emissive !== 'object') m.emissive.copy(lin(extra.emissive));
    return m;
  }
  function seeded(seed) { var s = seed >>> 0; return function () { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; }; }

  /** Merge many (geometry, matrix) pairs into one non-indexed BufferGeometry (keeps draw calls low). */
  function merge(parts) {
    var pos = [], nor = [], uv = [];
    var v = new THREE.Vector3(), n = new THREE.Vector3(), nm = new THREE.Matrix3();
    parts.forEach(function (p) {
      var g = p.g.index ? p.g.toNonIndexed() : p.g;
      var P = g.attributes.position, N = g.attributes.normal, U = g.attributes.uv;
      nm.getNormalMatrix(p.m);
      for (var i = 0; i < P.count; i++) {
        v.fromBufferAttribute(P, i).applyMatrix4(p.m); pos.push(v.x, v.y, v.z);
        if (N) { n.fromBufferAttribute(N, i).applyMatrix3(nm).normalize(); nor.push(n.x, n.y, n.z); } else nor.push(0, 1, 0);
        if (U) uv.push(U.getX(i), U.getY(i)); else uv.push(0, 0);
      }
    });
    var out = new THREE.BufferGeometry();
    out.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
    out.setAttribute('normal', new THREE.Float32BufferAttribute(nor, 3));
    out.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
    return out;
  }
  function M(x, y, z, rx, ry, rz, sx, sy, sz) {
    var m = new THREE.Matrix4();
    m.compose(new THREE.Vector3(x, y, z), new THREE.Quaternion().setFromEuler(new THREE.Euler(rx || 0, ry || 0, rz || 0)), new THREE.Vector3(sx || 1, sy || 1, sz || 1));
    return m;
  }

  // ---------------------------------------------------------------- court
  var SURFACES = {
    green: { name: 'Green Synthetic', mat: '#1f7a4f', apron: '#17603d', grain: 0.06, wood: false, floor: '#264d3a' },
    blue: { name: 'Blue Pro Court', mat: '#1e56a8', apron: '#173f7c', grain: 0.05, wood: false, floor: '#1a2f55' },
    wood: { name: 'Premium Maple', mat: null, apron: null, grain: 0, wood: true, floor: '#b98a55' },
    tournament: { name: 'Tournament Mat', mat: '#2b8a5c', apron: '#1b5ea0', grain: 0.05, wood: false, floor: '#163a66' }
  };

  var COURT_MARGIN = 1.6; // metres of mat/floor drawn around the lines
  function drawCourtTexture(surfaceId) {
    var S = SURFACES[surfaceId] || SURFACES.green;
    var W = C.DOUBLES_WIDTH + COURT_MARGIN * 2, L = C.LENGTH + COURT_MARGIN * 2;
    var ppm = 170;                          // pixels per metre -> lines ~7 px wide
    var cw = Math.round(W * ppm), ch = Math.round(L * ppm);
    var c = canvas(cw, ch), g = c.getContext('2d');
    var rnd = seeded(77);
    if (S.wood) {
      // maple planks running along the length
      var plank = 0.07 * ppm;
      for (var x = 0; x < cw; x += plank) {
        var tone = 175 + Math.floor(rnd() * 40);
        g.fillStyle = 'rgb(' + (tone + 30) + ',' + (tone - 15) + ',' + (tone - 70) + ')';
        g.fillRect(x, 0, plank + 1, ch);
        var seg = 0;
        while (seg < ch) {
          var len = (1.2 + rnd() * 2.4) * ppm;
          g.fillStyle = 'rgba(80,45,10,' + (0.05 + rnd() * 0.08) + ')';
          g.fillRect(x, seg, plank, len);
          g.fillStyle = 'rgba(40,20,5,0.35)'; g.fillRect(x, seg + len - 1, plank, 2);
          seg += len;
        }
        g.fillStyle = 'rgba(40,20,5,0.25)'; g.fillRect(x, 0, 1.5, ch);
      }
      for (var k = 0; k < 900; k++) { g.fillStyle = 'rgba(90,50,15,' + (rnd() * 0.07) + ')'; g.fillRect(rnd() * cw, rnd() * ch, 1 + rnd() * 3, 20 + rnd() * 80); }
    } else {
      g.fillStyle = S.apron; g.fillRect(0, 0, cw, ch);
      var inset = (COURT_MARGIN - 0.55) * ppm;
      g.fillStyle = S.mat; g.fillRect(inset, inset, cw - 2 * inset, ch - 2 * inset);
      // fine synthetic grain
      var img = g.getImageData(0, 0, cw, ch), d = img.data;
      for (var i = 0; i < d.length; i += 4) { var nse = (rnd() - 0.5) * 255 * S.grain; d[i] += nse; d[i + 1] += nse; d[i + 2] += nse; }
      g.putImageData(img, 0, 0);
    }
    // ---- regulation lines (40 mm, measured to outer edges)
    var lw = C.LINE_WIDTH * ppm;
    function X(m) { return (m + W / 2) * ppm; }   // court x(m) -> px
    function Z(m) { return (m + L / 2) * ppm; }
    g.fillStyle = '#f7f7f2';
    function vline(xm, z0, z1, inward) { var px = X(xm) - (inward > 0 ? 0 : lw); g.fillRect(px, Z(z0), lw, Z(z1) - Z(z0)); }
    function hline(zm, x0, x1, inward) { var pz = Z(zm) - (inward > 0 ? 0 : lw); g.fillRect(X(x0), pz, X(x1) - X(x0), lw); }
    var HW = C.DOUBLES_HALF_WIDTH, SW = C.SINGLES_HALF_WIDTH, HL = C.HALF_LENGTH;
    vline(-HW, -HL, HL, 1); vline(HW, -HL, HL, -1);            // doubles sidelines
    vline(-SW, -HL, HL, 1); vline(SW, -HL, HL, -1);            // singles sidelines
    hline(-HL, -HW, HW, 1); hline(HL, -HW, HW, -1);            // back boundary lines
    hline(-(HL - 0.76), -HW, HW, -1); hline(HL - 0.76, -HW, HW, 1);   // doubles long service lines
    hline(-C.SHORT_SERVICE, -HW, HW, -1); hline(C.SHORT_SERVICE, -HW, HW, 1); // short service lines
    // centre lines (short service line -> back line), straddling x=0
    g.fillRect(X(0) - lw / 2, Z(-HL), lw, Z(-C.SHORT_SERVICE) - Z(-HL));
    g.fillRect(X(0) - lw / 2, Z(C.SHORT_SERVICE), lw, Z(HL) - Z(C.SHORT_SERVICE));
    var t = tex(c, { aniso: 8 });
    t.generateMipmaps = true; t.minFilter = THREE.LinearMipmapLinearFilter;
    return { texture: t, width: W, length: L };
  }

  function buildCourt(surfaceId) {
    var S = SURFACES[surfaceId] || SURFACES.green;
    var group = new THREE.Group(); group.name = 'court';
    var ct = drawCourtTexture(surfaceId);
    var mat = std(0xffffff, S.wood ? 0.42 : 0.82, 0, { map: ct.texture });
    if (S.wood) { mat.roughness = 0.38; mat.envMapIntensity = 0.9; }
    var court = new THREE.Mesh(new THREE.PlaneGeometry(ct.width, ct.length), mat);
    court.rotation.x = -Math.PI / 2; court.position.y = 0.004; court.receiveShadow = true;
    group.add(court);
    group.add(buildNet());
    return group;
  }

  // ---------------------------------------------------------------- net
  function buildNet() {
    var g = new THREE.Group(); g.name = 'net';
    // mesh texture: 19 mm dark twine squares
    var c = canvas(128, 128), x = c.getContext('2d');
    x.clearRect(0, 0, 128, 128); x.strokeStyle = 'rgba(20,20,24,0.95)'; x.lineWidth = 7;
    x.beginPath(); x.moveTo(0, 64); x.lineTo(128, 64); x.moveTo(64, 0); x.lineTo(64, 128); x.stroke();
    var nt = new THREE.CanvasTexture(c); nt.wrapS = nt.wrapT = THREE.RepeatWrapping; nt.repeat.set(6.1 / 0.019, 0.76 / 0.019);
    nt.anisotropy = 4;
    var segs = 40;
    var geo = new THREE.PlaneGeometry(C.NET_POST_X * 2, 0.76, segs, 1);
    var p = geo.attributes.position;
    for (var i = 0; i < p.count; i++) {
      var px = p.getX(i), py = p.getY(i);
      var top = root.BMCore.netHeightAt(px);
      p.setY(i, py > 0 ? top - 0.04 : top - 0.76);
    }
    geo.computeVertexNormals();
    var net = new THREE.Mesh(geo, new THREE.MeshStandardMaterial({ map: nt, transparent: true, alphaTest: 0.25, side: THREE.DoubleSide, roughness: 0.9, color: lin(0x222228) }));
    net.castShadow = true;
    g.add(net);
    // white tape along the sagging top
    var pts = [];
    for (var k = 0; k <= segs; k++) { var xx = -C.NET_POST_X + k * (C.NET_POST_X * 2 / segs); pts.push(new THREE.Vector3(xx, root.BMCore.netHeightAt(xx) - 0.018, 0)); }
    var tape = new THREE.Mesh(new THREE.TubeGeometry(new THREE.CatmullRomCurve3(pts), 60, 0.02, 6, false), std(0xf5f5f0, 0.6));
    tape.scale.z = 0.5; tape.castShadow = true;
    g.add(tape);
    // side bands & posts (posts stand on the doubles sidelines)
    var postMat = std(0x1c2533, 0.35, 0.6);
    [-1, 1].forEach(function (s) {
      var post = new THREE.Mesh(new THREE.CylinderGeometry(0.022, 0.026, C.NET_HEIGHT_POST + 0.02, 14), postMat);
      post.position.set(s * (C.NET_POST_X + 0.02), (C.NET_HEIGHT_POST + 0.02) / 2, 0); post.castShadow = true;
      var cap = new THREE.Mesh(new THREE.SphereGeometry(0.028, 12, 8), std(0xd4af37, 0.3, 0.8));
      cap.position.set(s * (C.NET_POST_X + 0.02), C.NET_HEIGHT_POST + 0.025, 0);
      var base = new THREE.Mesh(new THREE.CylinderGeometry(0.2, 0.24, 0.06, 20), postMat);
      base.position.set(s * (C.NET_POST_X + 0.12), 0.03, 0); base.castShadow = true; base.receiveShadow = true;
      g.add(post, cap, base);
    });
    return g;
  }

  // ---------------------------------------------------------------- equipment
  var RACKETS = {
    carbon: { name: 'Pro Carbon', frame: 0x1b1f2a, accent: 0xd4af37, string: 0xf2f2f2, grip: 0x101010, shaft: 0x2b2f3a, type: 'Balanced' },
    light: { name: 'Featherlite', frame: 0xf2f4f8, accent: 0x29b6f6, string: 0xffffff, grip: 0x29b6f6, shaft: 0xdfe6ee, type: 'Lightweight' },
    power: { name: 'Thunder Power', frame: 0xb71c1c, accent: 0x111111, string: 0xfff176, grip: 0x212121, shaft: 0x2a0e0e, type: 'Head-heavy' },
    speed: { name: 'Aero Speed', frame: 0x00a86b, accent: 0x0b3d2e, string: 0xe0f7fa, grip: 0x0b3d2e, shaft: 0x0b3d2e, type: 'Head-light' },
    control: { name: 'Precision Control', frame: 0x283593, accent: 0xf5f5f5, string: 0xffccbc, grip: 0x7986cb, shaft: 0x1a237e, type: 'Even balance' }
  };

  function stringTexture() {
    var c = canvas(128, 128), x = c.getContext('2d');
    x.clearRect(0, 0, 128, 128); x.strokeStyle = '#ffffff'; x.lineWidth = 2;
    for (var i = 4; i < 128; i += 10) { x.beginPath(); x.moveTo(i, 0); x.lineTo(i, 128); x.moveTo(0, i); x.lineTo(128, i); x.stroke(); }
    var t = new THREE.CanvasTexture(c); t.anisotropy = 4; return t;
  }
  var _stringTex = null;

  /**
   * Racket model. Local frame: grip centre at origin, shaft along +Y, string face normal = +Z.
   * Racket head centre sits at y = HEAD_Y.
   */
  function buildRacket(cfg) {
    cfg = Object.assign({}, RACKETS.carbon, cfg || {});
    var g = new THREE.Group(); g.name = 'racket';
    var frameMat = std(cfg.frame, 0.28, 0.35), accMat = std(cfg.accent, 0.3, 0.5), shaftMat = std(cfg.shaft, 0.25, 0.4);
    var head = new THREE.Mesh(new THREE.TorusGeometry(1, 0.055, 6, 36), frameMat);
    head.scale.set(0.112, 0.142, 0.115); head.position.y = 0.515;
    var shaft = new THREE.Mesh(new THREE.CylinderGeometry(0.0042, 0.0048, 0.27, 8), shaftMat); shaft.position.y = 0.235;
    var tj = new THREE.Mesh(new THREE.ConeGeometry(0.012, 0.05, 8), accMat); tj.position.y = 0.385; tj.rotation.x = Math.PI;
    var grip = new THREE.Mesh(new THREE.CylinderGeometry(0.0135, 0.0125, 0.21, 10), std(cfg.grip, 0.85));
    var butt = new THREE.Mesh(new THREE.CylinderGeometry(0.016, 0.016, 0.018, 10), accMat); butt.position.y = -0.11;
    _stringTex = _stringTex || stringTexture();
    var strings = new THREE.Mesh(new THREE.CircleGeometry(1, 32), new THREE.MeshStandardMaterial({ map: _stringTex, color: lin(cfg.string), transparent: true, alphaTest: 0.3, side: THREE.DoubleSide, roughness: 0.5 }));
    strings.scale.set(0.108, 0.137, 1); strings.position.y = 0.515;
    [head, shaft, tj, grip, butt].forEach(function (m) { m.castShadow = true; g.add(m); });
    g.add(strings);
    g.userData.headY = 0.515;
    g.userData.materials = { frame: frameMat, accent: accMat, strings: strings.material, grip: grip.material, shaft: shaftMat };
    return g;
  }

  function featherTexture(theme) {
    var c = canvas(256, 128), x = c.getContext('2d');
    x.clearRect(0, 0, 256, 128);
    var n = 16;
    for (var i = 0; i < n; i++) {
      var cx = (i + 0.5) * 256 / n;
      x.fillStyle = theme.feather || '#fbfbf8';
      x.beginPath(); x.moveTo(cx - 3, 128); x.quadraticCurveTo(cx - 9, 30, cx, 2); x.quadraticCurveTo(cx + 9, 30, cx + 3, 128); x.fill();
      x.strokeStyle = 'rgba(0,0,0,0.25)'; x.lineWidth = 1; x.beginPath(); x.moveTo(cx, 128); x.lineTo(cx, 4); x.stroke();
    }
    x.fillStyle = theme.band || '#c62828'; x.fillRect(0, 100, 256, 8); x.fillRect(0, 84, 256, 3);
    var t = new THREE.CanvasTexture(c); t.encoding = THREE.sRGBEncoding; return t;
  }
  var SHUTTLE_THEMES = {
    classic: { name: 'Classic Feather', feather: '#fbfbf8', band: '#c62828', cork: 0xf4efe6 },
    gold: { name: 'Gold Edition', feather: '#fff3c4', band: '#b8860b', cork: 0xf7e7b4 },
    neon: { name: 'Neon Night', feather: '#e6ff7a', band: '#00b0ff', cork: 0xeeff99 },
    ruby: { name: 'Ruby', feather: '#ffe3e3', band: '#8e0000', cork: 0xffd6d6 }
  };
  /** Shuttle model: cork towards local +Z (flight direction). Real size 68 x 85 mm. */
  function buildShuttle(themeId) {
    var th = SHUTTLE_THEMES[themeId] || SHUTTLE_THEMES.classic;
    var g = new THREE.Group(); g.name = 'shuttle';
    var cork = new THREE.Mesh(new THREE.SphereGeometry(0.0128, 14, 10, 0, Math.PI * 2, 0, Math.PI / 2), std(th.cork, 0.55));
    cork.rotation.x = Math.PI / 2; cork.position.z = 0.0; cork.castShadow = true;
    var base = new THREE.Mesh(new THREE.CylinderGeometry(0.0128, 0.0128, 0.012, 14), std(0x1f1f1f, 0.5));
    base.rotation.x = Math.PI / 2; base.position.z = -0.006;
    var skirt = new THREE.Mesh(new THREE.CylinderGeometry(0.034, 0.0135, 0.07, 16, 1, true),
      new THREE.MeshStandardMaterial({ map: featherTexture(th), transparent: true, alphaTest: 0.35, side: THREE.DoubleSide, roughness: 0.75 }));
    skirt.rotation.x = Math.PI / 2; skirt.position.z = -0.047; skirt.castShadow = true;
    g.add(cork, base, skirt);
    return g;
  }

  // ---------------------------------------------------------------- crowd
  var CROWD_COLORS = [0xe53935, 0x1e88e5, 0xfdd835, 0x43a047, 0xffffff, 0x8e24aa, 0xff7043, 0x26c6da, 0x263238, 0xf06292, 0x9ccc65, 0x5d4037];
  var SKIN = [0xf1c27d, 0xe0ac69, 0xc68642, 0x8d5524, 0xffdbac, 0x6b4226];

  /**
   * Seating block of `rows` x `cols` seats on a stepped tier. Returns {group, seats:[{pos,yaw}]}
   */
  function seatingBlock(o) {
    var grp = new THREE.Group();
    var rows = o.rows, cols = o.cols, rise = o.rise || 0.42, depth = o.depth || 0.85, sw = o.seatW || 0.55;
    var seats = [];
    var stepParts = [];
    var stepGeo = new THREE.BoxGeometry(cols * sw + 0.4, rise, depth);
    for (var r = 0; r < rows; r++) {
      stepParts.push({ g: stepGeo, m: M(0, r * rise + rise / 2, -r * depth, 0, 0, 0) });
      for (var c = 0; c < cols; c++) seats.push({ x: (c - (cols - 1) / 2) * sw, y: (r + 1) * rise, z: -r * depth - 0.1 });
    }
    var steps = new THREE.Mesh(merge(stepParts), std(o.stepColor || 0x2a3344, 0.85));
    steps.receiveShadow = true;
    grp.add(steps);
    // seats (instanced)
    var seatGeo = merge([{ g: new THREE.BoxGeometry(0.46, 0.08, 0.42), m: M(0, 0.04, 0) }, { g: new THREE.BoxGeometry(0.46, 0.42, 0.07), m: M(0, 0.25, -0.2) }]);
    var inst = new THREE.InstancedMesh(seatGeo, std(o.seatColor || 0x1565c0, 0.6), seats.length);
    var m4 = new THREE.Matrix4();
    seats.forEach(function (s, i) { m4.makeTranslation(s.x, s.y, s.z); inst.setMatrixAt(i, m4); });
    grp.add(inst);
    return { group: grp, seats: seats };
  }

  /** Instanced spectators bound to seat world positions. */
  function Crowd(seatWorld, opts) {
    opts = opts || {};
    var n = seatWorld.length;
    var rnd = seeded(opts.seed || 3);
    var bodyGeo = merge([{ g: new THREE.CylinderGeometry(0.17, 0.2, 0.55, 8), m: M(0, 0.32, 0) }, { g: new THREE.BoxGeometry(0.36, 0.14, 0.3), m: M(0, 0.05, 0.1) }]);
    var headGeo = new THREE.SphereGeometry(0.11, 10, 8);
    this.bodies = new THREE.InstancedMesh(bodyGeo, std(0xffffff, 0.85), n);
    this.heads = new THREE.InstancedMesh(headGeo, std(0xffffff, 0.6), n);
    this.data = [];
    var col = new THREE.Color();
    for (var i = 0; i < n; i++) {
      var s = seatWorld[i];
      var present = rnd() < (opts.fill == null ? 0.88 : opts.fill);
      this.data.push({ x: s.x, y: s.y, z: s.z, yaw: s.yaw, phase: rnd() * 6.28, amp: 0.5 + rnd(), present: present, excite: 0 });
      col.setHex(CROWD_COLORS[Math.floor(rnd() * CROWD_COLORS.length)]).convertSRGBToLinear(); if (opts.dim) col.multiplyScalar(opts.dim);
      this.bodies.setColorAt(i, col);
      col.setHex(SKIN[Math.floor(rnd() * SKIN.length)]).convertSRGBToLinear(); if (opts.dim) col.multiplyScalar(opts.dim);
      this.heads.setColorAt(i, col);
    }
    this.bodies.instanceMatrix.setUsage(THREE.DynamicDrawUsage);
    this.heads.instanceMatrix.setUsage(THREE.DynamicDrawUsage);
    this.group = new THREE.Group(); this.group.add(this.bodies, this.heads);
    this.excitement = 0;
    this.time = 0;
    this._m = new THREE.Matrix4(); this._q = new THREE.Quaternion(); this._e = new THREE.Euler(); this._v = new THREE.Vector3(); this._s = new THREE.Vector3(1, 1, 1);
    this.update(0, true);
  }
  Crowd.prototype.cheer = function (amount) { this.excitement = Math.min(1.5, this.excitement + (amount || 1)); };
  Crowd.prototype.update = function (dt, force) {
    this.time += dt;
    this.excitement = Math.max(0, this.excitement - dt * 0.45);
    // update only a slice per frame for performance (full refresh every 3 frames)
    this._slice = ((this._slice || 0) + 1) % 3;
    var ex = this.excitement;
    for (var i = 0; i < this.data.length; i++) {
      if (!force && (i % 3) !== this._slice) continue;
      var d = this.data[i];
      if (!d.present) { this._m.makeScale(0.0001, 0.0001, 0.0001); this.bodies.setMatrixAt(i, this._m); this.heads.setMatrixAt(i, this._m); continue; }
      var bob = Math.sin(this.time * (1.2 + d.amp) + d.phase) * 0.015;
      var jump = ex > 0.25 ? Math.max(0, Math.sin(this.time * 9 + d.phase)) * 0.18 * Math.min(1, ex) * d.amp : 0;
      var stand = ex > 0.6 && d.amp > 1.1 ? 0.25 : 0;
      this._e.set(0, d.yaw, 0); this._q.setFromEuler(this._e);
      this._v.set(d.x, d.y + bob + jump + stand, d.z);
      this._m.compose(this._v, this._q, this._s); this.bodies.setMatrixAt(i, this._m);
      this._v.y += 0.7; this._m.compose(this._v, this._q, this._s); this.heads.setMatrixAt(i, this._m);
    }
    this.bodies.instanceMatrix.needsUpdate = true; this.heads.instanceMatrix.needsUpdate = true;
  };

  // ---------------------------------------------------------------- boards & screens
  var SPONSORS = ['FYNPLAY PRO', 'SHUTTLE MAX', 'AERO SPORTS', 'NOVA ENERGY', 'SKYLINE BANK', 'PULSE WEAR', 'ZEN WATER', 'APEX GRIP'];
  function adTexture(text, bg, fg, sub) {
    var c = canvas(1024, 128), x = c.getContext('2d');
    var grd = x.createLinearGradient(0, 0, 1024, 0); grd.addColorStop(0, bg[0]); grd.addColorStop(1, bg[1]);
    x.fillStyle = grd; x.fillRect(0, 0, 1024, 128);
    x.fillStyle = 'rgba(255,255,255,0.08)'; for (var i = 0; i < 1024; i += 6) x.fillRect(i, 0, 2, 128);
    x.fillStyle = fg; x.font = '900 64px Arial, sans-serif'; x.textAlign = 'center'; x.textBaseline = 'middle';
    x.fillText(text, 512, sub ? 54 : 66);
    if (sub) { x.font = '600 26px Arial'; x.fillStyle = 'rgba(255,255,255,0.75)'; x.fillText(sub, 512, 104); }
    return tex(c);
  }

  function adBoards(group, radiusX, radiusZ, palette, emissive) {
    var boards = [];
    var h = 0.75;
    var specs = [];
    var lenX = radiusX * 2, lenZ = radiusZ * 2;
    var segs = [
      { x: 0, z: -radiusZ, ry: 0, len: lenX }, { x: 0, z: radiusZ, ry: Math.PI, len: lenX },
      { x: -radiusX, z: 0, ry: Math.PI / 2, len: lenZ }, { x: radiusX, z: 0, ry: -Math.PI / 2, len: lenZ }
    ];
    var si = 0;
    segs.forEach(function (s) {
      var n = Math.max(1, Math.round(s.len / 4));
      for (var i = 0; i < n; i++) {
        var off = (i - (n - 1) / 2) * (s.len / n);
        var t = adTexture(SPONSORS[si++ % SPONSORS.length], palette[si % palette.length], '#ffffff');
        var mat = new THREE.MeshStandardMaterial({ map: t, emissive: 0xffffff, emissiveMap: t, emissiveIntensity: emissive || 0.35, roughness: 0.5 });
        var b = new THREE.Mesh(new THREE.BoxGeometry(s.len / n - 0.05, h, 0.12), mat);
        var dx = Math.cos(s.ry) * off, dz = -Math.sin(s.ry) * off;
        b.position.set(s.x + dx, h / 2, s.z + dz); b.rotation.y = s.ry;
        b.castShadow = false; b.receiveShadow = true;
        group.add(b); boards.push(b);
      }
    });
    return boards;
  }

  /** Live scoreboard (canvas texture refreshed on demand). */
  function Scoreboard(w, h, style) {
    this.c = canvas(1024, Math.round(1024 * h / w));
    this.t = tex(this.c);
    this.style = style || {};
    this.mesh = new THREE.Mesh(new THREE.PlaneGeometry(w, h), new THREE.MeshBasicMaterial({ map: this.t, toneMapped: false }));
    this.draw({ names: ['PLAYER', 'OPPONENT'], score: [0, 0], games: [0, 0], server: 0, title: 'FYNPLAY BADMINTON PRO' });
  }
  Scoreboard.prototype.draw = function (s) {
    var c = this.c, x = c.getContext('2d'), W = c.width, H = c.height;
    var g = x.createLinearGradient(0, 0, 0, H); g.addColorStop(0, '#0b1730'); g.addColorStop(1, '#050b18');
    x.fillStyle = g; x.fillRect(0, 0, W, H);
    x.strokeStyle = '#d4af37'; x.lineWidth = 8; x.strokeRect(4, 4, W - 8, H - 8);
    x.fillStyle = '#d4af37'; x.font = '800 ' + Math.round(H * 0.11) + 'px Arial'; x.textAlign = 'center';
    x.fillText(s.title || 'FYNPLAY BADMINTON PRO', W / 2, H * 0.16);
    var rowH = H * 0.3;
    for (var i = 0; i < 2; i++) {
      var y = H * 0.27 + i * (rowH + H * 0.05);
      x.fillStyle = i === 0 ? 'rgba(16,185,129,0.18)' : 'rgba(59,130,246,0.18)'; x.fillRect(20, y, W - 40, rowH);
      x.textAlign = 'left'; x.fillStyle = '#ffffff'; x.font = '700 ' + Math.round(rowH * 0.45) + 'px Arial';
      x.fillText((s.server === i ? '● ' : '   ') + (s.names[i] || '').toUpperCase().slice(0, 18), 40, y + rowH * 0.66);
      x.textAlign = 'right'; x.fillStyle = '#9fb3c8'; x.font = '700 ' + Math.round(rowH * 0.42) + 'px Arial';
      x.fillText(String(s.games[i]), W - 220, y + rowH * 0.66);
      x.fillStyle = '#ffe082'; x.font = '900 ' + Math.round(rowH * 0.7) + 'px Arial';
      x.fillText(String(s.score[i]), W - 50, y + rowH * 0.76);
    }
    this.t.needsUpdate = true;
  };

  // ---------------------------------------------------------------- stadium parts
  function hallShell(group, o) {
    // floor
    var floorC = canvas(512, 512), fx = floorC.getContext('2d');
    fx.fillStyle = o.floor || '#20324d'; fx.fillRect(0, 0, 512, 512);
    var rnd = seeded(5);
    for (var i = 0; i < 4000; i++) { fx.fillStyle = 'rgba(255,255,255,' + rnd() * 0.03 + ')'; fx.fillRect(rnd() * 512, rnd() * 512, 2, 2); }
    if (o.floorPlanks) { for (var k = 0; k < 512; k += 16) { fx.fillStyle = 'rgba(0,0,0,0.12)'; fx.fillRect(k, 0, 1, 512); } }
    var floor = new THREE.Mesh(new THREE.PlaneGeometry(o.size[0], o.size[1]), std(0xffffff, o.floorRough || 0.6, 0, { map: tex(floorC, { repeat: [o.size[0] / 6, o.size[1] / 6] }) }));
    floor.rotation.x = -Math.PI / 2; floor.receiveShadow = true; group.add(floor);
    // walls + ceiling
    var wallMat = std(o.wall || 0x0f1a2e, 0.9);
    var hw = o.size[0] / 2, hl = o.size[1] / 2, H = o.height || 13;
    [[0, -hl, 0, o.size[0]], [0, hl, Math.PI, o.size[0]], [-hw, 0, Math.PI / 2, o.size[1]], [hw, 0, -Math.PI / 2, o.size[1]]].forEach(function (w) {
      var m = new THREE.Mesh(new THREE.PlaneGeometry(w[3], H), wallMat); m.position.set(w[0], H / 2, w[1]); m.rotation.y = w[2]; group.add(m);
    });
    var ceil = new THREE.Mesh(new THREE.PlaneGeometry(o.size[0], o.size[1]), std(o.ceiling || 0x0a1322, 0.95));
    ceil.rotation.x = Math.PI / 2; ceil.position.y = H; group.add(ceil);
    // roof trusses
    if (o.trusses !== false) {
      var parts = [];
      for (var z = -hl + 3; z < hl; z += 4.5) {
        parts.push({ g: new THREE.BoxGeometry(o.size[0], 0.25, 0.25), m: M(0, H - 0.6, z) });
        parts.push({ g: new THREE.BoxGeometry(o.size[0], 0.12, 0.12), m: M(0, H - 1.6, z) });
        for (var x = -hw + 1; x < hw; x += 2) parts.push({ g: new THREE.BoxGeometry(0.08, 1.1, 0.08), m: M(x, H - 1.1, z, 0, 0, 0.6) });
      }
      group.add(new THREE.Mesh(merge(parts), std(o.truss || 0x3a4556, 0.5, 0.6)));
    }
  }

  function lightRig(group, o) {
    // emissive light panels over the court (visual) — actual lighting comes from the light setup
    var parts = [];
    var rows = o.rows || 3, cols = o.cols || 4;
    for (var r = 0; r < rows; r++) for (var c = 0; c < cols; c++) {
      parts.push({ g: new THREE.BoxGeometry(1.1, 0.12, 0.6), m: M((c - (cols - 1) / 2) * (o.spanX || 3.2), o.y || 11, (r - (rows - 1) / 2) * (o.spanZ || 5)) });
    }
    var mesh = new THREE.Mesh(merge(parts), new THREE.MeshStandardMaterial({ color: 0xffffff, emissive: o.color || 0xfff6e0, emissiveIntensity: o.intensity || 1.6 }));
    group.add(mesh);
    return mesh;
  }

  function umpireChair(group, x, z) {
    var mat = std(0x1e2a3d, 0.5, 0.4), seat = std(0x0e7c66, 0.6);
    var parts = [];
    [[-0.3, -0.3], [0.3, -0.3], [-0.3, 0.3], [0.3, 0.3]].forEach(function (p) { parts.push({ g: new THREE.CylinderGeometry(0.03, 0.03, 1.6, 6), m: M(p[0], 0.8, p[1]) }); });
    parts.push({ g: new THREE.BoxGeometry(0.8, 0.06, 0.8), m: M(0, 1.6, 0) });
    parts.push({ g: new THREE.BoxGeometry(0.8, 0.06, 0.4), m: M(0, 0.6, 0.45) });
    var frame = new THREE.Mesh(merge(parts), mat); frame.castShadow = true;
    var chair = new THREE.Mesh(merge([{ g: new THREE.BoxGeometry(0.5, 0.08, 0.5), m: M(0, 1.68, 0) }, { g: new THREE.BoxGeometry(0.5, 0.6, 0.06), m: M(0, 2.0, 0.25) }]), seat);
    var desk = new THREE.Mesh(new THREE.BoxGeometry(0.7, 0.05, 0.3), std(0xdddddd, 0.4)); desk.position.set(0, 2.05, -0.38);
    var g = new THREE.Group(); g.add(frame, chair, desk); g.position.set(x, 0, z); g.rotation.y = x > 0 ? -Math.PI / 2 : Math.PI / 2;
    group.add(g);
    return g;
  }

  function lineJudgeChairs(group) {
    var parts = [];
    var spots = [[-4.2, -6.9], [4.2, -6.9], [-4.2, 6.9], [4.2, 6.9], [-4.3, -3], [4.3, -3], [-4.3, 3], [4.3, 3], [0, -7.6], [0, 7.6]];
    spots.forEach(function (s) {
      parts.push({ g: new THREE.BoxGeometry(0.45, 0.06, 0.45), m: M(s[0], 0.46, s[1]) });
      parts.push({ g: new THREE.BoxGeometry(0.45, 0.45, 0.05), m: M(s[0], 0.7, s[1] + (s[1] > 0 ? 0.2 : -0.2)) });
      [[-0.18, -0.18], [0.18, -0.18], [-0.18, 0.18], [0.18, 0.18]].forEach(function (l) { parts.push({ g: new THREE.BoxGeometry(0.03, 0.46, 0.03), m: M(s[0] + l[0], 0.23, s[1] + l[1]) }); });
    });
    var m = new THREE.Mesh(merge(parts), std(0x37474f, 0.6)); m.castShadow = true; group.add(m);
  }

  function benches(group, side) {
    var parts = [];
    parts.push({ g: new THREE.BoxGeometry(2.4, 0.08, 0.5), m: M(0, 0.45, 0) });
    parts.push({ g: new THREE.BoxGeometry(2.4, 0.5, 0.06), m: M(0, 0.72, -0.25) });
    [[-1.1], [1.1]].forEach(function (p) { parts.push({ g: new THREE.BoxGeometry(0.06, 0.45, 0.45), m: M(p[0], 0.22, 0) }); });
    var m = new THREE.Mesh(merge(parts), std(0x0e7c66, 0.6));
    m.position.set(side * 5.6, 0, 3.6); m.rotation.y = side * -Math.PI / 2; m.castShadow = true; group.add(m);
    var m2 = m.clone(); m2.position.z = -3.6; group.add(m2);
    // shuttle tubes & towels on bench
    var tube = new THREE.Mesh(new THREE.CylinderGeometry(0.045, 0.045, 0.8, 10), std(0x1565c0, 0.5));
    tube.rotation.z = Math.PI / 2; tube.position.set(side * 5.55, 0.54, 3.2); group.add(tube);
  }

  function tunnel(group, x, z, ry, color) {
    var g = new THREE.Group();
    var arch = new THREE.Mesh(new THREE.TorusGeometry(1.6, 0.25, 8, 20, Math.PI), std(color || 0xd4af37, 0.35, 0.7));
    arch.position.y = 1.0;
    var inside = new THREE.Mesh(new THREE.PlaneGeometry(3.0, 2.6), new THREE.MeshBasicMaterial({ color: 0x020408 }));
    inside.position.set(0, 1.3, -0.05);
    var sign = new THREE.Mesh(new THREE.PlaneGeometry(2.6, 0.45), new THREE.MeshBasicMaterial({ map: adTexture('PLAYERS ENTRANCE', ['#0b1730', '#0b1730'], '#d4af37'), toneMapped: false }));
    sign.position.set(0, 2.95, 0.05);
    g.add(arch, inside, sign); g.position.set(x, 0, z); g.rotation.y = ry; group.add(g);
  }

  function bigScreen(group, x, y, z, ry, w, h) {
    var sb = new Scoreboard(w, h);
    var frame = new THREE.Mesh(new THREE.BoxGeometry(w + 0.3, h + 0.3, 0.3), std(0x111827, 0.4, 0.6));
    var g = new THREE.Group(); sb.mesh.position.z = 0.16; g.add(frame, sb.mesh); g.position.set(x, y, z); g.rotation.y = ry; group.add(g);
    return sb;
  }

  function banners(group, list, y, radius) {
    list.forEach(function (b, i) {
      var c = canvas(256, 512), x = c.getContext('2d');
      var gr = x.createLinearGradient(0, 0, 0, 512); gr.addColorStop(0, b[0]); gr.addColorStop(1, b[1]);
      x.fillStyle = gr; x.fillRect(0, 0, 256, 512);
      x.fillStyle = 'rgba(255,255,255,0.9)'; x.font = '900 46px Arial'; x.textAlign = 'center';
      x.save(); x.translate(128, 256); x.rotate(-Math.PI / 2); x.fillText(b[2], 0, 16); x.restore();
      var m = new THREE.Mesh(new THREE.PlaneGeometry(1.6, 3.2), new THREE.MeshStandardMaterial({ map: tex(c), side: THREE.DoubleSide, roughness: 0.9 }));
      var a = (i / list.length) * Math.PI * 2;
      m.position.set(Math.cos(a) * radius, y, Math.sin(a) * radius); m.lookAt(0, y, 0);
      group.add(m);
    });
  }

  function extraCourt(group, x, z, surface, withNet) {
    var ct = drawCourtTexture(surface);
    var m = new THREE.Mesh(new THREE.PlaneGeometry(ct.width, ct.length), std(0xffffff, 0.8, 0, { map: ct.texture }));
    m.rotation.x = -Math.PI / 2; m.position.set(x, 0.003, z); m.receiveShadow = true; group.add(m);
    if (withNet !== false) { var n = buildNet(); n.position.set(x, 0, z); group.add(n); }
  }

  // ---------------------------------------------------------------- stadiums
  var STADIUMS = {
    arena: { name: 'Professional Indoor Arena', desc: 'Competition court, tiered seats, bright rigs & digital scoreboard', crowd: 1.0, unlock: 0 },
    championship: { name: 'International Championship Arena', desc: 'Huge bowl, giant screens, umpire & line judges, presentation stage', crowd: 1.4, unlock: 3 },
    complex: { name: 'Modern Sports Complex', desc: 'Glass facade, three courts, daylight & training zone', crowd: 0.45, unlock: 1 },
    night: { name: 'Premium Night Arena', desc: 'Dark stands, focused spotlights & LED ribbon boards', crowd: 1.1, unlock: 2 },
    academy: { name: 'Training Academy', desc: 'Practice courts, coaching bench, targets & equipment', crowd: 0.15, unlock: 0 }
  };

  function addLights(scene, o, quality) {
    var lights = [];
    var hemi = new THREE.HemisphereLight(o.sky || 0xdfe9ff, o.ground || 0x1a2233, o.hemi == null ? 0.55 : o.hemi);
    scene.add(hemi); lights.push(hemi);
    var key = new THREE.DirectionalLight(o.keyColor || 0xffffff, o.key == null ? 1.6 : o.key);
    key.position.set(o.keyPos ? o.keyPos[0] : 3, o.keyPos ? o.keyPos[1] : 14, o.keyPos ? o.keyPos[2] : 4);
    key.castShadow = quality !== 'low';
    var sm = quality === 'high' ? 2048 : 1024;
    key.shadow.mapSize.set(sm, sm);
    var sc = key.shadow.camera; sc.left = -6; sc.right = 6; sc.top = 9; sc.bottom = -9; sc.near = 4; sc.far = 30;
    key.shadow.bias = -0.0004; key.shadow.normalBias = 0.02;
    scene.add(key); scene.add(key.target); lights.push(key);
    var fill = new THREE.DirectionalLight(o.fillColor || 0xbfd4ff, o.fill == null ? 0.45 : o.fill);
    fill.position.set(-6, 9, -8); scene.add(fill); lights.push(fill);
    (o.spots || []).forEach(function (s) {
      var sp = new THREE.SpotLight(s.color || 0xffffff, s.i || 2, 40, s.angle || 0.5, 0.5, 1.2);
      sp.position.set(s.p[0], s.p[1], s.p[2]); sp.target.position.set(s.t[0], s.t[1], s.t[2]);
      scene.add(sp); scene.add(sp.target); lights.push(sp);
    });
    return lights;
  }

  function stands(group, o) {
    // returns world seats for the crowd
    var all = [];
    o.blocks.forEach(function (b) {
      var blk = seatingBlock({ rows: b.rows, cols: b.cols, seatColor: b.seatColor || o.seatColor, stepColor: o.stepColor, rise: b.rise, depth: b.depth });
      blk.group.position.set(b.x, b.y || 0, b.z); blk.group.rotation.y = b.ry;
      group.add(blk.group);
      blk.group.updateMatrixWorld(true);
      var v = new THREE.Vector3();
      blk.seats.forEach(function (s) {
        v.set(s.x, s.y, s.z).applyMatrix4(blk.group.matrixWorld);
        all.push({ x: v.x, y: v.y, z: v.z, yaw: b.ry });
      });
    });
    return all;
  }

  function sideStandBlocks(distX, distZ, rows, colsSide, colsEnd, ends) {
    var b = [];
    var lenSide = colsSide * 0.55;
    // long sides face the court (rotate so -Z of block faces outwards)
    var nSide = 3;
    for (var i = 0; i < nSide; i++) {
      var z = (i - (nSide - 1) / 2) * (lenSide + 1.2);
      b.push({ x: -distX, z: z, ry: Math.PI / 2, rows: rows, cols: colsSide });
      b.push({ x: distX, z: z, ry: -Math.PI / 2, rows: rows, cols: colsSide });
    }
    if (ends) {
      b.push({ x: 0, z: -distZ, ry: 0, rows: rows, cols: colsEnd });
      if (ends > 1) b.push({ x: 0, z: distZ, ry: Math.PI, rows: rows, cols: colsEnd });
    }
    return b;
  }

  /**
   * Build a stadium. Returns { group, crowd, scoreboards[], update(dt), lights, fog, background, envColor }
   */
  function buildStadium(id, scene, quality) {
    var group = new THREE.Group(); group.name = 'stadium_' + id;
    var res = { id: id, group: group, crowd: null, scoreboards: [], animated: [] };
    var crowdScale = quality === 'low' ? 0.5 : (quality === 'med' ? 0.8 : 1);
    var seats = [];
    if (id === 'arena') {
      hallShell(group, { size: [36, 44], floor: '#16243c', wall: 0x0c162a, ceiling: 0x070d18, height: 14 });
      seats = stands(group, { seatColor: 0x1565c0, stepColor: 0x202b3d, blocks: sideStandBlocks(8.2, 11.5, Math.round(9 * crowdScale) + 2, 16, 18, 1) });
      lightRig(group, { rows: 3, cols: 4, y: 11.5, spanX: 2.6, spanZ: 5.5 });
      adBoards(group, 4.9, 9.2, [['#0e7c66', '#0b3d2e'], ['#123a7a', '#0b1730'], ['#b8860b', '#7a5a00']], 0.45);
      res.scoreboards.push(bigScreen(group, 0, 7.2, -20.5, 0, 8, 3.2));
      tunnel(group, 0, 21.8, Math.PI, 0xd4af37);
      umpireChair(group, 4.55, 0);
      benches(group, -1);
      res.lights = addLights(scene, { hemi: 0.5, key: 1.7, fill: 0.5 }, quality);
      res.background = new THREE.Color(0x050a14);
    } else if (id === 'championship') {
      hallShell(group, { size: [50, 56], floor: '#0f2547', wall: 0x081226, ceiling: 0x050a16, height: 20, truss: 0x2a3345 });
      var bl = [];
      // bowl: several angled sections all around in two rings
      for (var ring = 0; ring < 2; ring++) {
        var rad = 11 + ring * 6.5, y0 = ring * 4.2;
        for (var k = 0; k < 12; k++) {
          var a = k / 12 * Math.PI * 2;
          bl.push({ x: Math.sin(a) * rad * 0.82, z: Math.cos(a) * rad, y: y0, ry: a + Math.PI, rows: Math.round(8 * crowdScale) + 2, cols: 12, seatColor: ring ? 0xb71c1c : 0xd4af37 });
        }
      }
      seats = stands(group, { stepColor: 0x1a2232, blocks: bl });
      lightRig(group, { rows: 4, cols: 5, y: 17, spanX: 3, spanZ: 5, intensity: 2 });
      adBoards(group, 5.2, 9.6, [['#8e0000', '#3b0000'], ['#d4af37', '#7a5a00'], ['#0b1730', '#123a7a']], 0.55);
      // centre-hung 4-sided jumbotron
      var jg = new THREE.Group(); jg.position.set(0, 13.5, 0);
      for (var s = 0; s < 4; s++) { var sb = bigScreen(jg, Math.sin(s * Math.PI / 2) * 2.6, 0, Math.cos(s * Math.PI / 2) * 2.6, s * Math.PI / 2, 5, 2.4); res.scoreboards.push(sb); }
      group.add(jg); res.animated.push(function (dt) { jg.rotation.y += dt * 0.05; });
      umpireChair(group, 4.55, 0); lineJudgeChairs(group); benches(group, -1);
      // presentation stage with podium
      var stage = new THREE.Mesh(new THREE.BoxGeometry(8, 0.6, 3), std(0x111827, 0.4, 0.3)); stage.position.set(0, 0.3, 12.2);
      var pod = new THREE.Mesh(merge([{ g: new THREE.BoxGeometry(1.2, 0.9, 1), m: M(0, 1.05, 0) }, { g: new THREE.BoxGeometry(1.2, 0.6, 1), m: M(-1.3, 0.9, 0) }, { g: new THREE.BoxGeometry(1.2, 0.4, 1), m: M(1.3, 0.8, 0) }]), std(0xd4af37, 0.3, 0.8));
      pod.position.set(0, 0, 12.2); group.add(stage, pod);
      banners(group, [['#d4af37', '#7a5a00', 'CHAMPIONS'], ['#0e7c66', '#0b3d2e', 'FYNPLAY'], ['#8e0000', '#3b0000', 'WORLD TOUR'], ['#123a7a', '#0b1730', 'GRAND FINAL']], 15, 21);
      res.lights = addLights(scene, { hemi: 0.45, key: 1.9, fill: 0.5, spots: [{ p: [0, 18, 10], t: [0, 0, 0], i: 1.2, angle: 0.45 }, { p: [0, 18, -10], t: [0, 0, 0], i: 1.2, angle: 0.45 }] }, quality);
      res.background = new THREE.Color(0x030712);
    } else if (id === 'complex') {
      hallShell(group, { size: [40, 34], floor: '#c9b28a', floorPlanks: true, wall: 0xd7dde5, ceiling: 0xe9eef3, height: 11, truss: 0x9aa6b5, floorRough: 0.5 });
      // glass facade with daylight on +X wall
      var gc = canvas(512, 256), gx = gc.getContext('2d');
      var sky = gx.createLinearGradient(0, 0, 0, 256); sky.addColorStop(0, '#7cc4ff'); sky.addColorStop(1, '#e8f6ff');
      gx.fillStyle = sky; gx.fillRect(0, 0, 512, 256);
      gx.fillStyle = 'rgba(60,120,80,0.65)'; for (var tr = 0; tr < 30; tr++) { gx.beginPath(); gx.arc(tr * 18, 230, 20 + (tr % 3) * 8, 0, Math.PI * 2); gx.fill(); }
      gx.strokeStyle = '#3c4a5c'; gx.lineWidth = 6; for (var mx = 0; mx <= 512; mx += 64) { gx.beginPath(); gx.moveTo(mx, 0); gx.lineTo(mx, 256); gx.stroke(); }
      gx.beginPath(); gx.moveTo(0, 128); gx.lineTo(512, 128); gx.stroke();
      var glass = new THREE.Mesh(new THREE.PlaneGeometry(34, 10), new THREE.MeshBasicMaterial({ map: tex(gc), toneMapped: false }));
      glass.position.set(19.9, 5, 0); glass.rotation.y = -Math.PI / 2; group.add(glass);
      extraCourt(group, 8.6, 0, 'green'); extraCourt(group, -8.6, 0, 'green');
      // wooden bleachers on -X side behind the left court
      seats = stands(group, { seatColor: 0xa0522d, stepColor: 0x8d6e63, blocks: [{ x: -14.5, z: 0, ry: Math.PI / 2, rows: Math.round(5 * crowdScale) + 1, cols: 26 }] });
      // training zone: racks & mats
      var tz = [];
      for (var w = 0; w < 6; w++) tz.push({ g: new THREE.BoxGeometry(1.8, 0.08, 0.9), m: M(-12 + w * 2.2, 0.04, -14.5) });
      tz.push({ g: new THREE.BoxGeometry(3, 1.6, 0.4), m: M(10, 0.8, -15.8) });
      group.add(new THREE.Mesh(merge(tz), std(0x37474f, 0.7)));
      lightRig(group, { rows: 3, cols: 9, y: 10.2, spanX: 3.8, spanZ: 6, intensity: 1.3 });
      res.lights = addLights(scene, { hemi: 0.9, sky: 0xffffff, ground: 0xb9a37f, key: 1.4, keyPos: [12, 12, 3], keyColor: 0xfff4e0, fill: 0.55 }, quality);
      res.background = new THREE.Color(0xdfe9f3);
    } else if (id === 'night') {
      hallShell(group, { size: [38, 46], floor: '#0a0f1c', wall: 0x05070d, ceiling: 0x020306, height: 15, truss: 0x1b2030 });
      seats = stands(group, { seatColor: 0x2b1f4d, stepColor: 0x0f1220, blocks: sideStandBlocks(8.4, 12, Math.round(10 * crowdScale) + 2, 16, 18, 2) });
      // LED ribbon boards (scrolling)
      var rc = canvas(2048, 64), rx = rc.getContext('2d');
      var rg = rx.createLinearGradient(0, 0, 2048, 0); rg.addColorStop(0, '#00e5ff'); rg.addColorStop(0.5, '#d500f9'); rg.addColorStop(1, '#00e5ff');
      rx.fillStyle = rg; rx.fillRect(0, 0, 2048, 64); rx.fillStyle = '#ffffff'; rx.font = '900 44px Arial';
      for (var q = 0; q < 6; q++) rx.fillText('★ FYNPLAY BADMINTON PRO ★ NIGHT SERIES', q * 360 - 40, 48);
      var rt = tex(rc); rt.wrapS = THREE.RepeatWrapping;
      var ribbonMat = new THREE.MeshBasicMaterial({ map: rt, toneMapped: false });
      [[-7.9, 0, Math.PI / 2], [7.9, 0, -Math.PI / 2]].forEach(function (r) {
        var rb = new THREE.Mesh(new THREE.PlaneGeometry(26, 0.6), ribbonMat); rb.position.set(r[0], 3.4, r[1]); rb.rotation.y = r[2]; group.add(rb);
      });
      res.animated.push(function (dt) { rt.offset.x = (rt.offset.x + dt * 0.04) % 1; });
      adBoards(group, 4.9, 9.2, [['#4a148c', '#12005e'], ['#006064', '#002f33']], 0.9);
      // volumetric-looking spotlight cones
      var coneMat = new THREE.MeshBasicMaterial({ color: 0xbfe8ff, transparent: true, opacity: 0.06, blending: THREE.AdditiveBlending, depthWrite: false, side: THREE.DoubleSide });
      [[-4, -5], [4, -5], [-4, 5], [4, 5]].forEach(function (p) {
        var cone = new THREE.Mesh(new THREE.ConeGeometry(3.2, 13, 24, 1, true), coneMat);
        cone.position.set(p[0] * 0.6, 6.5, p[1] * 0.6); group.add(cone);
        var lamp = new THREE.Mesh(new THREE.CylinderGeometry(0.35, 0.25, 0.4, 12), new THREE.MeshStandardMaterial({ color: 0x111111, emissive: 0xffffff, emissiveIntensity: 2 }));
        lamp.position.set(p[0] * 0.6, 13, p[1] * 0.6); group.add(lamp);
      });
      res.scoreboards.push(bigScreen(group, 0, 8.5, -22.5, 0, 9, 3.4));
      umpireChair(group, 4.55, 0);
      res.lights = addLights(scene, { hemi: 0.12, sky: 0x8090ff, ground: 0x000000, key: 2.3, keyColor: 0xf2f6ff, keyPos: [0, 16, 2], fill: 0.12, fillColor: 0x7c4dff,
        spots: [{ p: [-2.4, 13, -3], t: [0, 0, -3], i: 3, angle: 0.42 }, { p: [2.4, 13, 3], t: [0, 0, 3], i: 3, angle: 0.42 }, { p: [0, 6, -14], t: [0, 0, 0], i: 1.2, color: 0xd500f9, angle: 0.6 }] }, quality);
      res.background = new THREE.Color(0x010204);
      res.fog = new THREE.FogExp2(0x03040a, 0.018);
      res.crowdDim = 0.35;
    } else { // academy
      hallShell(group, { size: [34, 40], floor: '#b98a55', floorPlanks: true, wall: 0xf0e6d6, ceiling: 0xf7f3ea, height: 10, truss: 0x8d7b68, floorRough: 0.45 });
      extraCourt(group, 8.4, 0, 'wood'); extraCourt(group, -8.4, 0, 'wood'); extraCourt(group, 8.4, -16, 'wood', false);
      // windows
      var wc = canvas(256, 128), wx = wc.getContext('2d'); var wg = wx.createLinearGradient(0, 0, 0, 128); wg.addColorStop(0, '#9fd3ff'); wg.addColorStop(1, '#fdfdfd');
      wx.fillStyle = wg; wx.fillRect(0, 0, 256, 128); wx.strokeStyle = '#6d5a45'; wx.lineWidth = 8; wx.strokeRect(0, 0, 256, 128); wx.beginPath(); wx.moveTo(128, 0); wx.lineTo(128, 128); wx.stroke();
      var winMat = new THREE.MeshBasicMaterial({ map: tex(wc), toneMapped: false });
      for (var wi = 0; wi < 6; wi++) { var wm = new THREE.Mesh(new THREE.PlaneGeometry(4, 2), winMat); wm.position.set(-14 + wi * 5.6, 6.5, -19.9); group.add(wm); }
      // target mats, cones, shuttle tubes & coach bench
      var tgtC = canvas(128, 128), tg = tgtC.getContext('2d');
      ['#e53935', '#ffffff', '#e53935', '#ffffff', '#e53935'].forEach(function (col, i) { tg.fillStyle = col; tg.beginPath(); tg.arc(64, 64, 60 - i * 12, 0, Math.PI * 2); tg.fill(); });
      var tgtMat = new THREE.MeshStandardMaterial({ map: tex(tgtC), transparent: true, alphaTest: 0.1, roughness: 0.8 });
      [[8.4, -5.5], [9.6, -1.5], [-7.4, 4.5], [-9.2, -5]].forEach(function (p) { var t = new THREE.Mesh(new THREE.CircleGeometry(0.5, 24), tgtMat); t.rotation.x = -Math.PI / 2; t.position.set(p[0], 0.008, p[1]); group.add(t); });
      var cones = [];
      for (var cn = 0; cn < 10; cn++) cones.push({ g: new THREE.ConeGeometry(0.1, 0.25, 10), m: M(-12 + (cn % 5) * 1.1, 0.125, -13 + Math.floor(cn / 5) * 1.1) });
      group.add(new THREE.Mesh(merge(cones), std(0xff6f00, 0.6)));
      var tubes = [];
      for (var tb = 0; tb < 14; tb++) tubes.push({ g: new THREE.CylinderGeometry(0.045, 0.045, 0.8, 10), m: M(12 + (tb % 7) * 0.12, 0.5 + Math.floor(tb / 7) * 0.1, -12, 0, 0, Math.PI / 2) });
      group.add(new THREE.Mesh(merge(tubes), std(0x1565c0, 0.5)));
      var shelf = new THREE.Mesh(new THREE.BoxGeometry(1.2, 0.9, 0.5), std(0x6d4c41, 0.7)); shelf.position.set(12.3, 0.45, -12); group.add(shelf);
      benches(group, -1); benches(group, 1);
      seats = stands(group, { seatColor: 0x6d4c41, stepColor: 0x8d6e63, blocks: [{ x: 0, z: 15, ry: Math.PI, rows: 2, cols: 14 }] });
      // banners
      var acad = new THREE.Mesh(new THREE.PlaneGeometry(10, 1.2), new THREE.MeshBasicMaterial({ map: adTexture('FYNPLAY BADMINTON ACADEMY', ['#0e7c66', '#0b3d2e'], '#ffffff', 'Train • Compete • Win'), toneMapped: false }));
      acad.position.set(0, 7.5, -19.85); group.add(acad);
      lightRig(group, { rows: 3, cols: 6, y: 9.4, spanX: 4.5, spanZ: 6, intensity: 1.2 });
      res.lights = addLights(scene, { hemi: 0.95, sky: 0xfffaf0, ground: 0xb98a55, key: 1.25, keyColor: 0xfff1d6, fill: 0.5 }, quality);
      res.background = new THREE.Color(0xeee6d8);
    }
    if (seats.length) {
      var fill = STADIUMS[id].crowd >= 1 ? 0.92 : (id === 'complex' ? 0.45 : 0.3);
      res.crowd = new Crowd(seats, { seed: id.length * 31, fill: fill, dim: res.crowdDim });
      group.add(res.crowd.group);
    }
    scene.add(group);
    res.update = function (dt) {
      if (res.crowd) res.crowd.update(dt);
      for (var i = 0; i < res.animated.length; i++) res.animated[i](dt);
    };
    res.setScore = function (s) { res.scoreboards.forEach(function (b) { b.draw(s); }); };
    res.dispose = function () {
      scene.remove(group);
      (res.lights || []).forEach(function (l) { scene.remove(l); if (l.target) scene.remove(l.target); });
      group.traverse(function (o) {
        if (o.geometry) o.geometry.dispose();
        if (o.material) { (Array.isArray(o.material) ? o.material : [o.material]).forEach(function (m) { if (m.map) m.map.dispose(); m.dispose(); }); }
      });
    };
    return res;
  }

  /** Small PMREM environment so PBR materials get believable indoor reflections. */
  function makeEnvironment(renderer, top, bottom) {
    var pm = new THREE.PMREMGenerator(renderer);
    var sc = new THREE.Scene();
    var geo = new THREE.SphereGeometry(10, 24, 12);
    var c = canvas(16, 256), x = c.getContext('2d');
    var g = x.createLinearGradient(0, 0, 0, 256);
    g.addColorStop(0, top || '#8d97a6'); g.addColorStop(0.45, '#3e4654'); g.addColorStop(1, bottom || '#12151b');
    x.fillStyle = g; x.fillRect(0, 0, 16, 256);
    var t = new THREE.CanvasTexture(c);
    sc.add(new THREE.Mesh(geo, new THREE.MeshBasicMaterial({ map: t, side: THREE.BackSide })));
    var lamp = new THREE.Mesh(new THREE.BoxGeometry(4, 0.2, 1.2), new THREE.MeshBasicMaterial({ color: 0xbfc6d0 }));
    lamp.position.y = 9; sc.add(lamp);
    var rt = pm.fromScene(sc, 0.04);
    pm.dispose();
    return rt.texture;
  }

  root.BMWorld = {
    lin: lin, SURFACES: SURFACES, STADIUMS: STADIUMS, RACKETS: RACKETS, SHUTTLE_THEMES: SHUTTLE_THEMES, SKIN: SKIN,
    buildCourt: buildCourt, buildRacket: buildRacket, buildShuttle: buildShuttle, buildStadium: buildStadium,
    makeEnvironment: makeEnvironment, merge: merge, M: M, canvas: canvas, tex: tex, std: std, Scoreboard: Scoreboard
  };
})(typeof self !== 'undefined' ? self : this);
