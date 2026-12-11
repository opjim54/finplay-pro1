/*
 * FinPlay Badminton Pro — procedural athlete: rig, meshes, customisation and animation.
 *
 * Animation system
 *  - Hierarchical skeleton (pelvis/spine/chest/neck/head, 2-bone arms and legs).
 *  - Legs are fully IK driven by a procedural gait: each foot is planted in WORLD space and
 *    only moves during its swing phase, so there is no foot sliding at any speed/direction.
 *    Pelvis height is solved from the planted feet so legs never over-extend (lunges work).
 *  - Racket arm is IK driven from stroke curves authored in body space. Around contact the
 *    curve is blended to the real shuttle contact point so every swing meets the shuttle.
 *  - A small state machine (ready / move / swing / jump / lunge / serve / celebrate /
 *    dejected / wave / pickup) driven by the authoritative match state — never random.
 */
(function (root) {
  'use strict';
  var THREE = root.THREE;
  var W = root.BMWorld;
  var V3 = THREE.Vector3, Q = THREE.Quaternion;

  // ------------------------------------------------------------------ appearance
  var SKIN_TONES = ['#f6d3b3', '#eab68e', '#d49a6a', '#b07444', '#8a5530', '#5e3a1f'];
  var HAIR_COLORS = ['#1b1b1b', '#3b2418', '#6b4423', '#a8743a', '#d8b46a', '#b23a2a', '#7a7a7a', '#2a3f8f'];
  var HAIR_STYLES = ['short', 'buzz', 'spiky', 'side', 'curly', 'ponytail', 'bun', 'long', 'mohawk'];
  var JERSEYS = [
    { name: 'Emerald Pro', base: '#0e7c66', accent: '#d4af37', pattern: 'sash' },
    { name: 'Navy Royal', base: '#14284b', accent: '#38bdf8', pattern: 'stripes' },
    { name: 'Crimson Edge', base: '#b71c1c', accent: '#ffffff', pattern: 'chevron' },
    { name: 'Arctic White', base: '#f5f7fa', accent: '#0e7c66', pattern: 'side' },
    { name: 'Solar Gold', base: '#f2b705', accent: '#14284b', pattern: 'gradient' },
    { name: 'Violet Storm', base: '#5b2a86', accent: '#00e5ff', pattern: 'stripes' },
    { name: 'Midnight', base: '#111827', accent: '#f97316', pattern: 'sash' },
    { name: 'Coral Wave', base: '#ff6f61', accent: '#1e293b', pattern: 'gradient' }
  ];
  var SHORTS = ['#111827', '#f5f7fa', '#14284b', '#0e7c66', '#7f1d1d', '#374151'];
  var SHOES = [
    { name: 'Court Pro', upper: '#f5f7fa', accent: '#0e7c66', sole: '#d1d5db' },
    { name: 'Blaze', upper: '#111827', accent: '#f97316', sole: '#f5f5f5' },
    { name: 'Glide', upper: '#38bdf8', accent: '#ffffff', sole: '#1e293b' },
    { name: 'Royal', upper: '#14284b', accent: '#d4af37', sole: '#e5e7eb' },
    { name: 'Volt', upper: '#d9f99d', accent: '#111827', sole: '#ffffff' }
  ];
  var SOCKS = ['#ffffff', '#111827', '#0e7c66', '#d4af37', '#38bdf8'];
  var BANDS = ['none', '#ffffff', '#0e7c66', '#d4af37', '#ef4444', '#111827', '#38bdf8'];
  var ACCESSORIES = ['none', 'sport_glasses', 'wrist_tape', 'necklace', 'knee_sleeve'];

  function defaultAppearance() {
    return { gender: 'm', body: 'athletic', skin: 2, face: 0, hair: 'short', hairColor: 0, jersey: 0, shorts: 0, shoes: 0, socks: 0,
      socksLong: false, wristband: 2, headband: 'none', accessory: 'none', number: 7, racket: 'carbon', racketColors: null, height: 1.78, name: 'PLAYER' };
  }

  // ------------------------------------------------------------------ textures
  function jerseyTexture(j, number, name) {
    var c = W.canvas(512, 512), x = c.getContext('2d');
    x.fillStyle = j.base; x.fillRect(0, 0, 512, 512);
    x.fillStyle = j.accent;
    if (j.pattern === 'sash') { x.save(); x.translate(128, 256); x.rotate(-0.6); x.fillRect(-300, -26, 600, 52); x.restore(); }
    else if (j.pattern === 'stripes') { for (var i = 0; i < 512; i += 64) x.fillRect(i, 0, 14, 512); }
    else if (j.pattern === 'chevron') { x.beginPath(); x.moveTo(0, 150); x.lineTo(128, 230); x.lineTo(256, 150); x.lineTo(256, 190); x.lineTo(128, 270); x.lineTo(0, 190); x.fill(); }
    else if (j.pattern === 'side') { x.fillRect(110, 0, 36, 512); x.fillRect(366, 0, 36, 512); }
    else if (j.pattern === 'gradient') { var g = x.createLinearGradient(0, 512, 0, 0); g.addColorStop(0, j.accent); g.addColorStop(0.55, j.base); x.fillStyle = g; x.fillRect(0, 0, 512, 512); }
    // collar & hem
    x.fillStyle = j.accent; x.fillRect(0, 0, 512, 16); x.fillRect(0, 498, 512, 14);
    // fabric weave
    x.fillStyle = 'rgba(255,255,255,0.035)'; for (var k = 0; k < 512; k += 4) x.fillRect(0, k, 512, 1);
    // back: name + number (u = 0.5 is the back of the lathe)
    x.fillStyle = j.pattern === 'gradient' ? '#ffffff' : j.accent;
    x.textAlign = 'center';
    x.font = '800 42px Arial'; x.fillText(String(name || '').toUpperCase().slice(0, 12), 256, 150);
    x.font = '900 150px Arial'; x.fillText(String(number == null ? 7 : number), 256, 300);
    // small chest logo on the front (u = 0 / 1 wraps)
    x.font = '900 34px Arial'; x.fillText('FP', 470, 120); x.fillText('FP', 42, 120);
    var t = W.tex(c); t.wrapS = THREE.RepeatWrapping; return t;
  }

  // ------------------------------------------------------------------ geometry helpers
  /** Tapered limb from y=0 down to y=-len. profile: array of radii (top..bottom). */
  function limbGeo(len, radii, segs) {
    var pts = [];
    var n = radii.length;
    for (var i = n - 1; i >= 0; i--) pts.push(new THREE.Vector2(Math.max(0.001, radii[i]), -len * i / (n - 1)));
    // close caps
    pts.unshift(new THREE.Vector2(0.0005, -len - radii[n - 1] * 0.6));
    pts.push(new THREE.Vector2(0.0005, radii[0] * 0.6));
    return new THREE.LatheGeometry(pts, segs || 12);
  }
  function torsoGeo(h, radii, depthScale) {
    var g = limbGeo(h, radii, 16);
    g.rotateZ(Math.PI); // grow upwards (rotating about Z keeps the lathe's back (u=0.5) at -Z)
    g.scale(1, 1, depthScale || 0.62);
    return g;
  }

  // ------------------------------------------------------------------ Athlete
  var BODY = {
    athletic: { shoulder: 1.0, chest: 1.0, limb: 1.0, hip: 1.0 },
    lean: { shoulder: 0.93, chest: 0.9, limb: 0.88, hip: 0.95 },
    strong: { shoulder: 1.08, chest: 1.1, limb: 1.15, hip: 1.04 }
  };

  function Athlete(app) {
    this.app = Object.assign(defaultAppearance(), app || {});
    this.root = new THREE.Group();
    this.build();
    this.feet = null;
    this.t = 0;
    this.state = 'ready';
    this.blend = { swing: 0 };
    this.jumpY = 0;
    this.split = 0;
    this.lungeW = 0;
    this.overheadW = 0;
    this.lookAt = null;
    this.onStep = null;
    this.celebrate = 0; this.dejected = 0; this.wave = 0; this.pickup = 0; this.serveHold = 0;
    this._tmp = { a: new V3(), b: new V3(), c: new V3(), d: new V3(), e: new V3(), q: new Q(), q2: new Q(), m: new THREE.Matrix4() };
  }

  Athlete.prototype.build = function () {
    var a = this.app;
    var s = (a.height || 1.78) / 1.78 * (a.gender === 'f' ? 0.96 : 1);
    var B = BODY[a.body] || BODY.athletic;
    var fem = a.gender === 'f';
    this.scale = s;
    var skin = W.std(SKIN_TONES[a.skin % SKIN_TONES.length], 0.55, 0, { envMapIntensity: 0.6 });
    var jersey = JERSEYS[a.jersey % JERSEYS.length];
    var shirt = W.std(0xffffff, 0.82, 0, { map: jerseyTexture(jersey, a.number, a.name) });
    var sleeve = W.std(jersey.base, 0.82);
    var shorts = W.std(SHORTS[a.shorts % SHORTS.length], 0.85);
    var shoe = SHOES[a.shoes % SHOES.length];
    var shoeMat = W.std(shoe.upper, 0.45), shoeAcc = W.std(shoe.accent, 0.4), soleMat = W.std(shoe.sole, 0.7);
    var sockMat = W.std(SOCKS[a.socks % SOCKS.length], 0.9);
    var hairMat = W.std(HAIR_COLORS[a.hairColor % HAIR_COLORS.length], 0.6);
    this.mats = { skin: skin, shirt: shirt, sleeve: sleeve, shorts: shorts };

    // dimensions
    var D = this.D = {
      pelvisY: 0.98 * s, spine: 0.11 * s, chest: 0.22 * s, neck: 0.19 * s, head: 0.10 * s,
      shoulderX: (fem ? 0.175 : 0.19) * s * B.shoulder, shoulderY: 0.16 * s,
      upper: 0.29 * s, fore: 0.26 * s, hand: 0.075 * s,
      hipX: (fem ? 0.1 : 0.092) * s * B.hip, hipY: -0.04 * s, thigh: 0.44 * s, shin: 0.43 * s, ankle: 0.07 * s
    };
    var r = this.root;
    function bone(name, parent, x, y, z) { var b = new THREE.Object3D(); b.name = name; b.position.set(x, y, z); parent.add(b); return b; }
    function mesh(geo, mat, parent, cast) { var m = new THREE.Mesh(geo, mat); m.castShadow = cast !== false; parent.add(m); return m; }

    var pelvis = this.pelvis = bone('pelvis', r, 0, D.pelvisY, 0);
    var spine = this.spine = bone('spine', pelvis, 0, D.spine, 0);
    var chest = this.chest = bone('chest', spine, 0, D.chest, 0);
    var neck = this.neck = bone('neck', chest, 0, D.neck, 0);
    var head = this.head = bone('head', neck, 0, D.head, 0);

    // pelvis / shorts
    var hipR = 0.15 * s * B.hip * (fem ? 1.06 : 1);
    mesh(torsoGeo(0.17 * s, [hipR * 0.92, hipR * 0.97, hipR * 0.93, hipR * 0.88], 0.66), shorts, pelvis).position.y = -0.075 * s;
    // torso (shirt)
    var cw = 0.155 * s * B.chest, sw = 0.19 * s * B.shoulder;
    var torso = mesh(torsoGeo(D.chest + 0.2 * s, [hipR * 0.92, cw * 0.95, cw * (fem ? 1.0 : 1.05), sw * 0.98, sw * 0.86, 0.07 * s], 0.6), shirt, spine);
    torso.position.y = -0.02 * s;
    // neck & head
    mesh(limbGeo(0.12 * s, [0.05 * s, 0.052 * s, 0.056 * s]), skin, neck).rotation.x = Math.PI;
    var headMesh = new THREE.Mesh(new THREE.SphereGeometry(0.1 * s, 28, 20), skin);
    headMesh.scale.set(0.9, 1.14, 1.0); headMesh.position.set(0, 0.11 * s, 0.01 * s); headMesh.castShadow = true; head.add(headMesh);
    var jaw = new THREE.Mesh(new THREE.SphereGeometry(0.07 * s, 18, 12), skin); jaw.scale.set(1.0, 0.8, 0.9); jaw.position.set(0, 0.055 * s, 0.022 * s); head.add(jaw);
    this.buildFace(head, s, skin, hairMat);
    this.buildHair(head, s, hairMat);
    if (a.headband && a.headband !== 'none') {
      var hb = new THREE.Mesh(new THREE.TorusGeometry(0.1 * s, 0.012 * s, 6, 24), W.std(a.headband, 0.8));
      hb.rotation.x = Math.PI / 2 - 0.15; hb.position.set(0, 0.175 * s, 0.005 * s); hb.scale.set(1.0, 1.1, 1); head.add(hb);
    }

    // arms
    var self = this;
    function arm(side) { // side: -1 = right (-X), +1 = left (+X)
      var sh = bone('shoulder' + side, chest, side * D.shoulderX, D.shoulderY, 0);
      var up = bone('upper' + side, sh, 0, 0, 0);
      var ua = 0.05 * s * B.limb, fa = 0.043 * s * B.limb;
      mesh(limbGeo(D.upper, [0.062 * s * B.shoulder, ua * 1.08, ua, ua * 0.86]), skin, up);
      mesh(limbGeo(0.13 * s, [0.066 * s * B.shoulder, 0.06 * s, 0.058 * s]), sleeve, up); // sleeve
      var fore = bone('fore' + side, up, 0, -D.upper, 0);
      mesh(limbGeo(D.fore, [ua * 0.82, fa * 1.05, fa * 0.9, 0.03 * s]), skin, fore);
      var elbow = new THREE.Mesh(new THREE.SphereGeometry(0.042 * s, 10, 8), skin); fore.add(elbow);
      var hand = bone('hand' + side, fore, 0, -D.fore, 0);
      var fist = new THREE.Mesh(new THREE.SphereGeometry(0.04 * s, 12, 10), skin); fist.scale.set(0.85, 1.25, 0.7); fist.position.y = -0.035 * s; fist.castShadow = true; hand.add(fist);
      if (side === -1 && a.wristband !== 'none' && BANDS[a.wristband] && BANDS[a.wristband] !== 'none') {
        var wb = new THREE.Mesh(new THREE.CylinderGeometry(0.037 * s, 0.037 * s, 0.05 * s, 12), W.std(BANDS[a.wristband], 0.9)); wb.position.y = -D.fore + 0.04 * s; fore.add(wb);
      }
      if (side === 1 && a.accessory === 'wrist_tape') {
        var wt = new THREE.Mesh(new THREE.CylinderGeometry(0.034 * s, 0.034 * s, 0.04 * s, 12), W.std('#f5f5f5', 0.9)); wt.position.y = -D.fore + 0.04 * s; fore.add(wt);
      }
      return { sh: sh, up: up, fore: fore, hand: hand };
    }
    this.armR = arm(-1); this.armL = arm(1);
    // racket in right hand: grip origin at the palm, shaft continues the hand direction
    this.racket = W.buildRacket(Object.assign({}, W.RACKETS[a.racket] || W.RACKETS.carbon, a.racketColors || {}));
    this.racket.position.set(0, -0.06 * s, 0.0);
    this.racket.rotation.x = Math.PI; // shaft (+Y) points along hand -Y
    this.armR.hand.add(this.racket);

    // legs
    function leg(side) {
      var hp = bone('hip' + side, pelvis, side * D.hipX, D.hipY, 0);
      var th = bone('thigh' + side, hp, 0, 0, 0);
      var tr = 0.085 * s * B.limb * (fem ? 1.05 : 1);
      mesh(limbGeo(D.thigh, [tr, tr * 1.02, tr * 0.88, tr * 0.68]), skin, th);
      var shortLeg = mesh(limbGeo(0.2 * s, [tr * 1.12, tr * 1.1, tr * 1.06]), shorts, th);
      var sh = bone('shin' + side, th, 0, -D.thigh, 0);
      var knee = new THREE.Mesh(new THREE.SphereGeometry(tr * 0.66, 10, 8), skin); sh.add(knee);
      mesh(limbGeo(D.shin, [tr * 0.66, tr * 0.74, tr * 0.56, tr * 0.42]), skin, sh);
      var sockLen = a.socksLong ? 0.3 * s : 0.11 * s;
      var sock = mesh(limbGeo(sockLen, [tr * 0.52, tr * 0.46, tr * 0.45]), sockMat, sh); sock.position.y = -D.shin + sockLen;
      if (side === 1 && a.accessory === 'knee_sleeve') { var ks = mesh(limbGeo(0.14 * s, [tr * 0.78, tr * 0.8, tr * 0.72]), W.std('#111827', 0.9), sh); ks.position.y = 0.05 * s; }
      var ft = bone('foot' + side, sh, 0, -D.shin, 0);
      // shoe built along +Z
      var shoeG = new THREE.Group();
      var upper = new THREE.Mesh(new THREE.SphereGeometry(0.06 * s, 14, 10), shoeMat); upper.scale.set(0.85, 0.62, 2.0); upper.position.set(0, -0.035 * s, 0.05 * s); upper.castShadow = true;
      var sole = new THREE.Mesh(new THREE.BoxGeometry(0.095 * s, 0.025 * s, 0.27 * s), soleMat); sole.position.set(0, -0.068 * s, 0.045 * s); sole.castShadow = true;
      var stripe = new THREE.Mesh(new THREE.BoxGeometry(0.1 * s, 0.018 * s, 0.12 * s), shoeAcc); stripe.position.set(0, -0.04 * s, 0.03 * s);
      shoeG.add(upper, sole, stripe); ft.add(shoeG);
      return { hip: hp, th: th, sh: sh, ft: ft };
    }
    this.legR = leg(-1); this.legL = leg(1);
    this.root.traverse(function (o) { if (o.isMesh) o.receiveShadow = false; });
  };

  Athlete.prototype.buildFace = function (head, s, skin, hairMat) {
    var f = this.app.face % 6;
    var white = W.std('#f8f8f6', 0.3), irisCols = ['#3b2418', '#1b1b1b', '#2e5c3a', '#2a4f8f', '#5a3a1f', '#222'];
    var iris = W.std(irisCols[f], 0.2), dark = W.std('#2a1a12', 0.7), lip = W.std(this.app.gender === 'f' ? '#b5574b' : '#9c5a4c', 0.5);
    var eyeY = 0.112 * s + (f % 3 - 1) * 0.003 * s, eyeX = (0.032 + (f % 2) * 0.003) * s, eyeZ = 0.089 * s;
    [-1, 1].forEach(function (sd) {
      var e = new THREE.Mesh(new THREE.SphereGeometry(0.0155 * s, 12, 10), white); e.position.set(sd * eyeX, eyeY, eyeZ + 0.002 * s); e.scale.set(1.2, 0.95, 0.5); head.add(e);
      var ir = new THREE.Mesh(new THREE.SphereGeometry(0.0085 * s, 10, 8), iris); ir.position.set(sd * eyeX, eyeY, eyeZ + 0.0065 * s); ir.scale.set(1, 1, 0.6); head.add(ir);
      var br = new THREE.Mesh(new THREE.BoxGeometry(0.03 * s, (0.0055 + (f % 3) * 0.0015) * s, 0.008 * s), hairMat); br.position.set(sd * eyeX, eyeY + 0.022 * s, eyeZ + 0.006 * s); br.rotation.z = sd * (0.12 - (f % 2) * 0.12); head.add(br);
      var ear = new THREE.Mesh(new THREE.SphereGeometry(0.022 * s, 10, 8), skin); ear.scale.set(0.42, 1, 0.68); ear.position.set(sd * 0.09 * s, 0.11 * s, -0.005 * s); head.add(ear);
    });
    var nose = new THREE.Mesh(new THREE.SphereGeometry(0.014 * s, 10, 8), skin); nose.scale.set(0.85, 1.5, 1.0); nose.position.set(0, 0.1 * s, 0.1 * s); head.add(nose);
    var mouth = new THREE.Mesh(new THREE.CylinderGeometry(0.0045 * s, 0.0045 * s, (0.032 + (f % 2) * 0.006) * s, 8), lip);
    mouth.rotation.z = Math.PI / 2; mouth.position.set(0, 0.06 * s, 0.086 * s); head.add(mouth);
    if (this.app.gender !== 'f' && (f === 3 || f === 5)) {
      var beard = new THREE.Mesh(new THREE.SphereGeometry(0.078 * s, 14, 10, 0, Math.PI * 2, Math.PI * 0.45, Math.PI * 0.45), hairMat);
      beard.position.set(0, 0.07 * s, 0.03 * s); beard.scale.set(1.08, 1, 1.05); head.add(beard);
    }
    if (this.app.accessory === 'sport_glasses') {
      var gm = W.std('#0f172a', 0.15, 0.6);
      var lens = new THREE.Mesh(new THREE.BoxGeometry(0.15 * s, 0.03 * s, 0.01 * s), gm); lens.position.set(0, eyeY, eyeZ + 0.02 * s); head.add(lens);
    }
    if (this.app.accessory === 'necklace') {
      var nk = new THREE.Mesh(new THREE.TorusGeometry(0.06 * s, 0.004 * s, 6, 20), W.std('#d4af37', 0.3, 0.9)); nk.rotation.x = Math.PI / 2 + 0.3; nk.position.set(0, -0.06 * s, 0.015 * s); head.add(nk);
    }
  };

  Athlete.prototype.buildHair = function (head, s, mat) {
    var st = this.app.hair;
    function add(geo, x, y, z, sx, sy, sz, rx) { var m = new THREE.Mesh(geo, mat); m.position.set(x * s, y * s, z * s); m.scale.set(sx || 1, sy || 1, sz || 1); if (rx) m.rotation.x = rx; m.castShadow = true; head.add(m); return m; }
    var cap = function (r, cover) { var g = new THREE.SphereGeometry(r * s, 24, 14, 0, Math.PI * 2, 0, Math.PI * (cover || 0.5)); g.rotateX(-0.32); return g; };
    if (st === 'buzz') add(cap(0.103, 0.5), 0, 0.12, -0.003, 0.96, 1.18, 1.06);
    else if (st === 'short') { add(cap(0.108, 0.52), 0, 0.12, -0.006, 0.97, 1.2, 1.08); add(new THREE.SphereGeometry(0.05 * s, 10, 8), 0, 0.2, 0.06, 1.6, 0.6, 0.9); }
    else if (st === 'side') { add(cap(0.11, 0.55), 0, 0.12, -0.008, 0.98, 1.2, 1.1); add(new THREE.SphereGeometry(0.06 * s, 10, 8), -0.04, 0.21, 0.05, 1.5, 0.55, 1.0, 0.2); }
    else if (st === 'spiky') {
      add(cap(0.106, 0.5), 0, 0.12, -0.005, 0.97, 1.18, 1.07);
      for (var i = 0; i < 9; i++) { var a = i / 9 * Math.PI * 2; add(new THREE.ConeGeometry(0.02 * s, 0.07 * s, 6), Math.cos(a) * 0.05, 0.225, Math.sin(a) * 0.05 + 0.01, 1, 1, 1).rotation.set(Math.sin(a) * 0.5, 0, -Math.cos(a) * 0.5); }
    } else if (st === 'curly') {
      add(cap(0.108, 0.52), 0, 0.12, -0.006, 0.97, 1.2, 1.08);
      for (var k = 0; k < 22; k++) { var b = k / 22 * Math.PI * 2, rr = 0.07 + (k % 3) * 0.012; add(new THREE.SphereGeometry(0.028 * s, 8, 6), Math.cos(b) * rr, 0.19 + (k % 2) * 0.03, Math.sin(b) * rr); }
    } else if (st === 'mohawk') {
      add(cap(0.102, 0.5), 0, 0.12, -0.003, 0.95, 1.17, 1.05);
      add(new THREE.BoxGeometry(0.03 * s, 0.07 * s, 0.2 * s), 0, 0.24, -0.01);
    } else if (st === 'ponytail') {
      add(cap(0.11, 0.56), 0, 0.12, -0.008, 0.98, 1.2, 1.1);
      var pt = add(limbGeo(0.2 * s, [0.03 * s, 0.035 * s, 0.025 * s, 0.01 * s]), 0, 0.17, -0.12, 1, 1, 1);
      pt.rotation.x = -0.5; this.ponytail = pt;
    } else if (st === 'bun') {
      add(cap(0.11, 0.56), 0, 0.12, -0.008, 0.98, 1.2, 1.1);
      add(new THREE.SphereGeometry(0.045 * s, 12, 10), 0, 0.22, -0.08);
    } else if (st === 'long') {
      add(cap(0.112, 0.6), 0, 0.12, -0.01, 0.99, 1.2, 1.1);
      var back = add(limbGeo(0.26 * s, [0.095 * s, 0.1 * s, 0.09 * s, 0.06 * s]), 0, 0.17, -0.045, 1, 1, 0.45);
      this.longHair = back;
    }
  };

  // ------------------------------------------------------------------ IK utilities & zero-GC scratch pool
  var _basis = new THREE.Matrix4(), _x = new V3(), _y = new V3(), _z = new V3(), _pq = new Q(), _wq = new Q();
  var _dirUp = new V3(), _dirLo = new V3(), _endP = new V3(), _refUp = new V3();
  var _S = new V3(), _N = new V3(), _P = new V3(), _E = new V3(), _D = new V3();
  var _dv0 = new V3(), _dv1 = new V3(), _hv = new V3(), _push = new V3(), _pull = new V3();
  var _fz = new V3(), _fy = new V3(0, 1, 0), _rotAxis = new V3();
  var _toC = new V3(), _rDir = new V3(), _handC = new V3(), _elbowPole = new V3(), _faceRef = new V3(), _freePole = new V3(), _rDirNeg = new V3();
  var _sHand = [0, 0, 0], _sDir = [0, 0, 0], _sFree = [0, 0, 0];
  var _sOut = { hand: _sHand, dir: _sDir, yaw: 0, pitch: 0, free: _sFree };
  var _handB = [0, 0, 0], _dirB = [0, 0, 0], _freeB = [0, 0, 0];
  var _hb = [0, 0, 0], _db = [0, 0, 0], _fb = [0, 0, 0];
  var _restArr = [[0, 0], [0, 0]];

  /** Orient `bone` so its local -Y points along worldDir, local +Z towards ref (world). */
  function aimBone(bone, worldDir, ref) {
    _y.copy(worldDir).normalize().negate();
    _z.copy(ref); _z.addScaledVector(_y, -_z.dot(_y));
    if (_z.lengthSq() < 1e-8) { _z.set(0, 0, 1); _z.addScaledVector(_y, -_z.dot(_y)); if (_z.lengthSq() < 1e-8) _z.set(1, 0, 0); }
    _z.normalize();
    _x.crossVectors(_y, _z).normalize();
    _basis.makeBasis(_x, _y, _z);
    _wq.setFromRotationMatrix(_basis);
    bone.parent.getWorldQuaternion(_pq);
    bone.quaternion.copy(_pq.invert().multiply(_wq));
    bone.updateMatrixWorld(true);
  }
  /** Orient bone with explicit world basis: local +Y along yDir, +Z along zDir. */
  function orientBone(bone, yDir, zDir) {
    _y.copy(yDir).normalize();
    _z.copy(zDir); _z.addScaledVector(_y, -_z.dot(_y));
    if (_z.lengthSq() < 1e-8) _z.set(0, 0, 1);
    _z.normalize(); _x.crossVectors(_y, _z).normalize();
    _basis.makeBasis(_x, _y, _z); _wq.setFromRotationMatrix(_basis);
    bone.parent.getWorldQuaternion(_pq);
    bone.quaternion.copy(_pq.invert().multiply(_wq));
    bone.updateMatrixWorld(true);
  }
  /** Analytic two-bone IK (zero allocations). pole: world direction the joint should point to. */
  function twoBoneIK(upper, lower, lenA, lenB, target, pole, zRefSign) {
    upper.getWorldPosition(_S);
    _D.subVectors(target, _S);
    var d = _D.length();
    var maxD = lenA + lenB - 1e-4;
    var dc = Math.max(0.02, Math.min(maxD, d));
    _N.copy(_D).divideScalar(d || 1);
    _P.copy(pole); _P.addScaledVector(_N, -_P.dot(_N));
    if (_P.lengthSq() < 1e-8) _P.set(0, 0, 1);
    _P.normalize();
    var cosA = (lenA * lenA + dc * dc - lenB * lenB) / (2 * lenA * dc);
    cosA = Math.max(-1, Math.min(1, cosA));
    var sinA = Math.sqrt(1 - cosA * cosA);
    _E.copy(_S).addScaledVector(_N, lenA * cosA).addScaledVector(_P, lenA * sinA);
    _dirUp.subVectors(_E, _S);
    _refUp.copy(_P).multiplyScalar(zRefSign);
    aimBone(upper, _dirUp, _refUp);
    _endP.copy(_S).addScaledVector(_N, dc);
    _dirLo.subVectors(_endP, _E);
    aimBone(lower, _dirLo, _refUp);
    return d <= maxD;
  }

  // ------------------------------------------------------------------ strokes (body space)
  // body frame: +Z forward (to the net), +X = player's LEFT, +Y up. Right-handed players.
  // key: [u, hand(x,y,z), racketDir(x,y,z), torsoYaw, torsoPitch, freeHand(x,y,z)]
  var READY = { hand: [-0.3, 1.12, 0.36], dir: [-0.15, 0.8, 0.55], free: [0.26, 1.05, 0.28] };
  var STROKES = {
    'over-fore': [
      [0.0, READY.hand, READY.dir, 0, 0.12, READY.free],
      [0.45, [-0.3, 1.56, -0.14], [0.25, -0.6, -0.72], -0.75, -0.05, [0.3, 1.95, 0.32]],
      [1.0, [-0.24, 2.18, 0.34], [-0.05, 0.92, 0.38], 0.15, 0.08, [0.2, 1.3, 0.2]],
      [1.6, [0.22, 1.0, 0.36], [0.45, -0.72, 0.5], 0.55, 0.25, [0.18, 1.05, 0.15]]
    ],
    'over-back': [
      [0.0, READY.hand, READY.dir, 0, 0.12, READY.free],
      [0.45, [0.18, 1.32, 0.02], [0.4, -0.85, -0.2], 1.0, 0.05, [0.35, 1.1, -0.1]],
      [1.0, [0.32, 2.05, -0.12], [0.25, 0.95, -0.1], 0.9, -0.05, [0.35, 1.1, -0.1]],
      [1.6, [0.4, 1.9, 0.05], [0.4, 0.6, 0.65], 0.6, 0.05, [0.3, 1.1, 0.1]]
    ],
    'side-fore': [
      [0.0, READY.hand, READY.dir, 0, 0.12, READY.free],
      [0.45, [-0.52, 1.25, -0.18], [-0.55, 0.35, -0.75], -0.55, 0.1, [0.32, 1.2, 0.2]],
      [1.0, [-0.5, 1.22, 0.34], [-0.62, 0.15, 0.76], 0.05, 0.12, [0.3, 1.15, 0.15]],
      [1.6, [0.12, 1.22, 0.42], [0.78, 0.2, 0.55], 0.35, 0.12, [0.25, 1.1, 0.1]]
    ],
    'side-back': [
      [0.0, READY.hand, READY.dir, 0, 0.12, READY.free],
      [0.45, [0.22, 1.22, 0.04], [0.6, 0.45, -0.62], 0.65, 0.12, [0.25, 1.15, -0.05]],
      [1.0, [0.46, 1.2, 0.38], [0.7, 0.18, 0.66], 0.25, 0.12, [0.25, 1.1, -0.05]],
      [1.6, [0.58, 1.32, 0.48], [0.5, 0.62, 0.6], 0.1, 0.1, [0.2, 1.1, 0.05]]
    ],
    'under-fore': [
      [0.0, READY.hand, READY.dir, 0, 0.15, READY.free],
      [0.45, [-0.42, 0.92, -0.12], [-0.3, -0.62, -0.72], -0.35, 0.35, [0.35, 1.25, -0.2]],
      [1.0, [-0.38, 0.6, 0.58], [-0.18, -0.25, 0.95], 0.05, 0.45, [0.4, 1.25, -0.25]],
      [1.6, [-0.25, 1.48, 0.6], [0.0, 0.9, 0.42], 0.15, 0.25, [0.35, 1.2, -0.15]]
    ],
    'under-back': [
      [0.0, READY.hand, READY.dir, 0, 0.15, READY.free],
      [0.45, [0.14, 0.96, 0.1], [0.42, -0.55, -0.3], 0.45, 0.35, [0.38, 1.2, -0.2]],
      [1.0, [0.34, 0.58, 0.58], [0.3, -0.28, 0.9], 0.2, 0.45, [0.4, 1.2, -0.25]],
      [1.6, [0.3, 1.38, 0.55], [0.2, 0.9, 0.35], 0.1, 0.25, [0.35, 1.15, -0.1]]
    ],
    'net-fore': [
      [0.0, READY.hand, READY.dir, 0, 0.15, READY.free],
      [0.45, [-0.34, 1.22, 0.32], [-0.2, 0.62, 0.76], -0.1, 0.25, [0.35, 1.2, -0.1]],
      [1.0, [-0.3, 1.08, 0.72], [-0.08, 0.3, 0.95], 0.05, 0.35, [0.38, 1.2, -0.15]],
      [1.6, [-0.26, 1.12, 0.76], [0.0, 0.55, 0.84], 0.05, 0.3, [0.35, 1.15, -0.1]]
    ],
    'net-back': [
      [0.0, READY.hand, READY.dir, 0, 0.15, READY.free],
      [0.45, [0.2, 1.2, 0.34], [0.25, 0.6, 0.75], 0.3, 0.25, [0.35, 1.2, -0.15]],
      [1.0, [0.3, 1.06, 0.72], [0.12, 0.3, 0.95], 0.2, 0.35, [0.38, 1.2, -0.2]],
      [1.6, [0.3, 1.1, 0.76], [0.05, 0.55, 0.84], 0.15, 0.3, [0.35, 1.15, -0.15]]
    ],
    'serve-fore': [
      [0.0, [-0.42, 1.0, -0.3], [-0.3, -0.15, -0.92], -0.35, 0.12, [0.02, 1.12, 0.45]],
      [0.6, [-0.48, 0.92, -0.32], [-0.25, -0.35, -0.9], -0.4, 0.14, [0.02, 1.08, 0.45]],
      [1.0, [-0.34, 0.92, 0.45], [-0.1, -0.35, 0.93], 0.0, 0.12, [0.1, 1.0, 0.3]],
      [1.6, [0.15, 1.72, 0.42], [0.3, 0.9, 0.25], 0.35, 0.05, [0.2, 1.0, 0.2]]
    ],
    'serve-back': [
      [0.0, [0.02, 1.04, 0.28], [0.12, -0.95, 0.2], 0.05, 0.12, [0.06, 1.04, 0.44]],
      [0.6, [0.03, 1.02, 0.22], [0.15, -0.92, 0.05], 0.05, 0.12, [0.06, 1.02, 0.45]],
      [1.0, [0.0, 1.03, 0.46], [0.02, -0.55, 0.83], 0.0, 0.12, [0.15, 0.95, 0.3]],
      [1.6, [0.0, 1.12, 0.62], [0.0, -0.15, 1.0], 0.0, 0.12, [0.15, 0.95, 0.3]]
    ]
  };

  function lerp3(a, b, t, out) { out[0] = a[0] + (b[0] - a[0]) * t; out[1] = a[1] + (b[1] - a[1]) * t; out[2] = a[2] + (b[2] - a[2]) * t; return out; }
  function copy3(src, out) { out[0] = src[0]; out[1] = src[1]; out[2] = src[2]; return out; }
  function smooth(t) { return t * t * (3 - 2 * t); }
  /** Sample a stroke at normalised time u where u=1 is contact, 1.6 follow-through end (zero allocations). */
  function sampleStroke(keys, u) {
    var k0 = keys[0], k1 = keys[keys.length - 1];
    for (var i = 0; i < keys.length - 1; i++) { if (u >= keys[i][0] && u <= keys[i + 1][0]) { k0 = keys[i]; k1 = keys[i + 1]; break; } }
    if (u > keys[keys.length - 1][0]) { k0 = k1 = keys[keys.length - 1]; }
    var span = Math.max(1e-4, k1[0] - k0[0]);
    var t = smooth(Math.max(0, Math.min(1, (u - k0[0]) / span)));
    lerp3(k0[1], k1[1], t, _sHand);
    lerp3(k0[2], k1[2], t, _sDir);
    lerp3(k0[5], k1[5], t, _sFree);
    _sOut.yaw = k0[3] + (k1[3] - k0[3]) * t;
    _sOut.pitch = k0[4] + (k1[4] - k0[4]) * t;
    return _sOut;
  }

  // ------------------------------------------------------------------ update
  Athlete.prototype.update = function (dt, drive) {
    this.t += dt;
    var s = this.scale, D = this.D, tmp = this._tmp;
    var yaw = drive.yaw;
    var cy = Math.cos(yaw), sy = Math.sin(yaw);
    function toWorldArr(vx, vy, vz, out) {
      out.set(drive.x + vx * cy + vz * sy, vy, drive.z - vx * sy + vz * cy);
      return out;
    }
    var speed = Math.sqrt(drive.vx * drive.vx + drive.vz * drive.vz);

    // --- swing timing
    var sw = drive.swing, u = -1, fam = null, keys = null;
    if (sw) {
      var famKey = (sw.family === 'jump' ? 'over' : sw.family) + '-' + (sw.hand === 'back' ? 'back' : 'fore');
      if (sw.family === 'serve') famKey = sw.hand === 'back' ? 'serve-back' : 'serve-fore';
      keys = STROKES[famKey] || STROKES['over-fore'];
      var pre = Math.max(0.05, sw.contactTime - sw.start);
      var post = Math.max(0.1, sw.end - sw.contactTime);
      var tt = drive.time;
      if (tt < sw.contactTime) u = Math.max(0, (tt - (sw.contactTime - pre)) / pre);
      else u = 1 + 0.6 * Math.min(1, (tt - sw.contactTime) / post);
      fam = famKey;
    }
    var swingW = this.blend.swing = this.blend.swing + ((sw ? 1 : 0) - this.blend.swing) * Math.min(1, dt * (sw ? 16 : 8));

    // --- jump / lunge / split
    var jumpTarget = 0;
    if (sw && sw.jump) {
      var tj = drive.time - (sw.contactTime - 0.32);
      if (tj > 0 && tj < 0.62) jumpTarget = Math.sin(Math.PI * tj / 0.62) * 0.42 * s;
    }
    if (this.mode === 'celebrate') jumpTarget = Math.max(0, Math.sin(this.t * 7.5)) * 0.25 * s;
    this.jumpY = jumpTarget > this.jumpY ? jumpTarget : this.jumpY + (jumpTarget - this.jumpY) * Math.min(1, dt * 18);
    var lungeT = (sw && sw.lunge && u > 0.25 && u < 1.5) ? 1 : 0;
    this.lungeW += (lungeT - this.lungeW) * Math.min(1, dt * 12);
    this.split = Math.max(0, this.split - dt * 3.5);
    var overT = (sw && (sw.family === 'over' || sw.family === 'jump') && u > 0.55 && u < 1.28) ? 1 : 0;
    this.overheadW += (overT - this.overheadW) * Math.min(1, dt * 12);

    // --- feet (world-planted gait)
    var stanceW = (0.15 + (drive.crouch || 0.1) * 0.6) * s;
    var leadT = 0.11;
    if (sw && sw.family === 'serve') {
      _restArr[0][0] = -0.14 * s; _restArr[0][1] = -0.12 * s;
      _restArr[1][0] = 0.12 * s; _restArr[1][1] = 0.22 * s;
    } else {
      _restArr[0][0] = -stanceW; _restArr[0][1] = 0.05 * s;
      _restArr[1][0] = stanceW; _restArr[1][1] = -0.04 * s;
    }
    if (!this.feet) {
      this.feet = [0, 1].map(function (i) {
        var p = new V3(); toWorldArr(_restArr[i][0], 0, _restArr[i][1], p);
        return { plant: p.clone(), pos: p.clone(), from: p.clone(), to: p.clone(), t: 1, dur: 0.2, swinging: false, lift: 0 };
      });
    }
    var airborne = this.jumpY > 0.04 * s;
    toWorldArr(_restArr[0][0], 0, _restArr[0][1], _dv0);
    _dv0.x += drive.vx * leadT; _dv0.z += drive.vz * leadT;
    toWorldArr(_restArr[1][0], 0, _restArr[1][1], _dv1);
    _dv1.x += drive.vx * leadT; _dv1.z += drive.vz * leadT;
    if (this.lungeW > 0.5 && sw && sw.contactWorld) {
      var cw = sw.contactWorld;
      var lx = cw[0] - drive.x, lz = cw[2] - drive.z, ll = Math.sqrt(lx * lx + lz * lz) || 1;
      _dv0.set(drive.x + lx / ll * 0.78 * s, 0, drive.z + lz / ll * 0.78 * s);
    }
    var f0 = this.feet[0], f1 = this.feet[1];
    var swingingCount = (f0.swinging ? 1 : 0) + (f1.swinging ? 1 : 0);
    if (!airborne) {
      var canDualStride = speed > 3.2 && swingingCount === 1 && ((f0.swinging && f0.t > 0.55) || (f1.swinging && f1.t > 0.55));
      if (swingingCount === 0 || canDualStride) {
        var worst = -1, worstErr = 0;
        for (var fi = 0; fi < 2; fi++) {
          var f = this.feet[fi]; if (f.swinging) continue;
          var dTarget = fi === 0 ? _dv0 : _dv1;
          var err = f.plant.distanceTo(dTarget);
          var thr = speed > 0.35 ? 0.07 * s : 0.16 * s;
          if (this.lungeW > 0.5 && fi === 0) thr = 0.08 * s;
          if (err > thr && err > worstErr) { worst = fi; worstErr = err; }
        }
        if (worst >= 0) {
          var ft = this.feet[worst];
          ft.swinging = true; ft.t = 0;
          ft.dur = Math.max(0.14, Math.min(0.28, 0.28 - speed * 0.025));
          if (this.lungeW > 0.5 && worst === 0) ft.dur = 0.16;
          ft.from.copy(ft.plant);
          ft.to.copy(worst === 0 ? _dv0 : _dv1);
          ft.to.x += drive.vx * ft.dur * 0.5; ft.to.z += drive.vz * ft.dur * 0.5;
          var other = this.feet[1 - worst].plant;
          var sep = ft.to.distanceTo(other);
          if (sep < 0.18 * s) {
            _push.subVectors(ft.to, other).setY(0);
            if (_push.lengthSq() < 1e-6) _push.set(1, 0, 0);
            _push.normalize();
            ft.to.copy(other).addScaledVector(_push, 0.2 * s);
          } else if (sep > 1.25 * s) {
            _pull.subVectors(ft.to, other).setY(0).normalize();
            ft.to.copy(other).addScaledVector(_pull, 1.25 * s);
          }
          ft.lift = (0.05 + Math.min(speed, 5) * 0.018) * s;
        }
      }
    }
    for (var k = 0; k < 2; k++) {
      var F = this.feet[k];
      if (airborne) {
        toWorldArr(_restArr[k][0] * 0.8, 0, _restArr[k][1], _hv);
        F.pos.set(_hv.x, this.jumpY * 0.7 + 0.08 * s, _hv.z);
        F.plant.set(_hv.x, 0, _hv.z); F.swinging = false; F.t = 1;
        continue;
      }
      if (F.swinging) {
        F.t += dt / F.dur;
        if (F.t >= 1) {
          F.t = 1; F.swinging = false; F.plant.copy(F.to); F.pos.copy(F.to);
          if (this.onStep) this.onStep(k, speed, this.lungeW > 0.5 && k === 0);
        } else {
          var e = smooth(F.t);
          F.pos.lerpVectors(F.from, F.to, e);
          F.pos.y = Math.sin(Math.PI * F.t) * F.lift;
        }
      } else { F.pos.copy(F.plant); F.pos.y = 0; }
    }

    // --- pelvis
    var crouch = (drive.crouch == null ? 0.1 : drive.crouch) * s;
    var bob = 0;
    if (f0.swinging) bob += Math.sin(Math.PI * f0.t) * 0.025 * s;
    if (f1.swinging) bob += Math.sin(Math.PI * f1.t) * 0.025 * s;
    var pelvisY = D.pelvisY - crouch + bob * 0.5 - this.split * 0.05 * s + this.jumpY;
    pelvisY -= this.lungeW * 0.28 * s;
    pelvisY += this.overheadW * 0.05 * s;
    if (this.mode === 'dejected') pelvisY -= 0.03 * s;
    if (this.mode === 'pickup') pelvisY -= 0.32 * s * (this.pickupW || 0);
    var px = drive.x, pz = drive.z;
    if (this.lungeW > 0.01 && sw && sw.contactWorld) {
      var cwx = sw.contactWorld[0] - drive.x, cwz = sw.contactWorld[2] - drive.z, cwl = Math.sqrt(cwx * cwx + cwz * cwz) || 1;
      px += cwx / cwl * 0.28 * s * this.lungeW; pz += cwz / cwl * 0.28 * s * this.lungeW;
    }
    var legLen = (D.thigh + D.shin) * 0.995;
    for (var q = 0; q < 2; q++) {
      var hipOff = (q === 0 ? -1 : 1) * D.hipX;
      var hx = px + hipOff * cy, hz = pz - hipOff * sy;
      var fp = this.feet[q].pos;
      var dh = Math.sqrt((fp.x - hx) * (fp.x - hx) + (fp.z - hz) * (fp.z - hz));
      if (dh < legLen) {
        var maxY = fp.y + D.ankle + Math.sqrt(legLen * legLen - dh * dh) - D.hipY;
        if (pelvisY > maxY) pelvisY = maxY;
      }
    }
    this.root.position.set(0, 0, 0);
    this.pelvis.position.set(px, pelvisY, pz);
    var pitchMove = 0;
    if (speed > 0.3) {
      var fwd = (drive.vx * sy + drive.vz * cy) / Math.max(speed, 1e-3);
      pitchMove = fwd * Math.min(speed, 5) * 0.03;
    }

    // --- torso
    var targetTorsoYaw = 0, targetTorsoPitch = 0.1 + crouch * 0.6 + pitchMove;
    var S = null;
    if (sw && keys) {
      S = sampleStroke(keys, u);
      targetTorsoYaw = S.yaw * swingW;
      targetTorsoPitch = targetTorsoPitch * (1 - swingW) + S.pitch * swingW;
      if (this.lungeW > 0.3) targetTorsoPitch += 0.22 * this.lungeW;
    }
    if (this.mode === 'celebrate') targetTorsoPitch = -0.12;
    else if (this.mode === 'dejected') targetTorsoPitch = 0.45;
    else if (this.mode === 'pickup') targetTorsoPitch = 0.15 + 1.1 * (this.pickupW || 0);
    var tLerp = Math.min(1, dt * 16);
    this._tYaw = (this._tYaw || 0) + (targetTorsoYaw - (this._tYaw || 0)) * tLerp;
    this._tPitch = (this._tPitch || 0.12) + (targetTorsoPitch - (this._tPitch || 0.12)) * tLerp;
    this.pelvis.rotation.set(0, yaw + this._tYaw * 0.35, 0);
    this.spine.rotation.set(this._tPitch * 0.55, this._tYaw * 0.35, 0);
    this.chest.rotation.set(this._tPitch * 0.45, this._tYaw * 0.3, 0);
    this.pelvis.updateMatrixWorld(true);

    // --- head look
    var look = drive.look;
    if (look) {
      var hp = tmp.a; this.neck.getWorldPosition(hp);
      var dl = tmp.b.subVectors(look, hp);
      var chestQ = tmp.q; this.chest.getWorldQuaternion(chestQ);
      dl.applyQuaternion(chestQ.invert());
      var hy = Math.atan2(dl.x, dl.z), hpch = -Math.atan2(dl.y, Math.sqrt(dl.x * dl.x + dl.z * dl.z));
      hy = Math.max(-1.1, Math.min(1.1, hy)); hpch = Math.max(-0.7, Math.min(0.5, hpch));
      this.neck.rotation.set(hpch * 0.4, hy * 0.4, 0);
      this.head.rotation.set(hpch * 0.6, hy * 0.6, 0);
    } else { this.neck.rotation.set(0, 0, 0); this.head.rotation.set(this.mode === 'dejected' ? 0.5 : 0, 0, 0); }

    // --- legs IK
    var fwdW = tmp.c.set(sy, 0, cy);
    for (var lg = 0; lg < 2; lg++) {
      var L = lg === 0 ? this.legR : this.legL;
      var fpos = this.feet[lg].pos;
      var ank = tmp.d.set(fpos.x, fpos.y + D.ankle, fpos.z);
      var pole = tmp.e.copy(fwdW);
      var signLg = lg === 0 ? -1 : 1;
      pole.x += signLg * cy * 0.15; pole.z -= signLg * sy * 0.15; pole.y = 0.15;
      twoBoneIK(L.th, L.sh, D.thigh, D.shin, ank, pole, 1);
      var toe = this.feet[lg].swinging ? Math.sin(Math.PI * this.feet[lg].t) * 0.5 : 0;
      _fz.set(sy, 0, cy);
      if (toe) { _rotAxis.set(cy, 0, -sy); _fz.applyAxisAngle(_rotAxis, -toe * 0.6); }
      orientBone(L.ft, _fy, _fz);
    }

    // --- arms
    var handTarget = tmp.a, racketDir = tmp.b, freeTarget = tmp.c;
    var rd = READY;
    var idleSwing = Math.sin(this.t * 2.2) * 0.02;
    _handB[0] = rd.hand[0]; _handB[1] = rd.hand[1] - crouch * 0.8 + idleSwing; _handB[2] = rd.hand[2];
    copy3(rd.dir, _dirB);
    _freeB[0] = rd.free[0]; _freeB[1] = rd.free[1] - crouch * 0.8; _freeB[2] = rd.free[2];
    if (speed > 0.6 && !sw) {
      var ph = f0.swinging ? f0.t : (f1.swinging ? -f1.t : 0);
      _freeB[2] += Math.sin(ph * Math.PI) * 0.12; _handB[2] -= Math.sin(ph * Math.PI) * 0.06;
    }
    if (this.mode === 'celebrate') {
      _handB[0] = -0.25; _handB[1] = 2.0 + Math.sin(this.t * 7.5) * 0.04; _handB[2] = 0.1;
      _dirB[0] = -0.2; _dirB[1] = 0.95; _dirB[2] = 0.1;
      _freeB[0] = 0.3; _freeB[1] = 2.0 + Math.cos(this.t * 7.5) * 0.04; _freeB[2] = 0.1;
    } else if (this.mode === 'dejected') {
      _handB[0] = -0.22; _handB[1] = 0.85; _handB[2] = 0.2;
      _dirB[0] = -0.1; _dirB[1] = -0.9; _dirB[2] = 0.3;
      _freeB[0] = 0.2; _freeB[1] = 0.85; _freeB[2] = 0.15;
    } else if (this.mode === 'wave') {
      _freeB[0] = 0.38; _freeB[1] = 1.85; _freeB[2] = 0.15 + Math.sin(this.t * 9) * 0.12;
    } else if (this.mode === 'pickup') {
      _freeB[0] = 0.12; _freeB[1] = 1.05 - 0.85 * (this.pickupW || 0); _freeB[2] = 0.5;
    }
    var useS = S && swingW > 0.01;
    if (useS) {
      lerp3(_handB, S.hand, swingW, _hb);
      lerp3(_dirB, S.dir, swingW, _db);
      lerp3(_freeB, S.free, swingW, _fb);
    } else {
      copy3(_handB, _hb); copy3(_dirB, _db); copy3(_freeB, _fb);
    }
    _hb[0] *= s; _hb[1] = _hb[1] * s - crouch * 0.3; _hb[2] *= s;
    _fb[0] *= s; _fb[1] *= s; _fb[2] *= s;

    toWorldArr(_hb[0], _hb[1], _hb[2], handTarget);
    handTarget.y += this.jumpY - this.lungeW * 0.22 * s;
    handTarget.x += px - drive.x; handTarget.z += pz - drive.z;
    racketDir.set(_db[0] * cy + _db[2] * sy, _db[1], -_db[0] * sy + _db[2] * cy).normalize();

    if (sw && sw.contactWorld && u >= 0) {
      var wC = u < 1 ? smooth(Math.max(0, (u - 0.55) / 0.45)) : Math.max(0, 1 - (u - 1) / 0.24);
      if (wC > 0) {
        var shoulder = tmp.d; this.armR.sh.getWorldPosition(shoulder);
        var C3 = tmp.e.set(sw.contactWorld[0], sw.contactWorld[1], sw.contactWorld[2]);
        _toC.subVectors(C3, shoulder);
        if (_toC.lengthSq() > 1e-4) {
          _rDir.copy(_toC).normalize().lerp(racketDir, 0.25).normalize();
          var headLen = 0.515 + 0.06;
          _handC.copy(C3).addScaledVector(_rDir, -headLen * s);
          handTarget.lerp(_handC, wC);
          racketDir.lerp(_rDir, wC).normalize();
        }
      }
    }

    _elbowPole.set(-cy * 0.8 - sy * 0.5, -0.6, sy * 0.8 - cy * 0.5);
    if (u >= 0 && fam && fam.indexOf('over') === 0) _elbowPole.set(-cy * 0.9, 0.2, sy * 0.9);
    twoBoneIK(this.armR.up, this.armR.fore, D.upper, D.fore + D.hand * 0.5, handTarget, _elbowPole, -1);

    // Smooth string-face flip for backhand vs forehand instead of snapping
    var targetFaceSign = (sw && sw.hand === 'back') ? -1 : 1;
    this._faceSign = (this._faceSign == null ? 1 : this._faceSign) + (targetFaceSign - (this._faceSign == null ? 1 : this._faceSign)) * Math.min(1, dt * 18);
    _faceRef.set(sy * this._faceSign, 0.15 * this._faceSign, cy * this._faceSign);
    _rDirNeg.copy(racketDir).negate();
    orientBone(this.armR.hand, _rDirNeg, _faceRef);

    toWorldArr(_fb[0], _fb[1], _fb[2], freeTarget);
    freeTarget.y += this.jumpY - this.lungeW * 0.2 * s;
    freeTarget.x += px - drive.x; freeTarget.z += pz - drive.z;
    _freePole.set(cy * 0.8 - sy * 0.4, -0.6, -sy * 0.8 - cy * 0.4);
    twoBoneIK(this.armL.up, this.armL.fore, D.upper, D.fore + D.hand * 0.5, freeTarget, _freePole, -1);

    if (this.ponytail) this.ponytail.rotation.x = -0.4 - Math.min(0.6, speed * 0.08) + Math.sin(this.t * 6) * 0.05 * Math.min(1, speed);
  };

  /** Racket head centre in world space (for trails / debug). */
  Athlete.prototype.racketHead = function (out) {
    out = out || new V3();
    out.set(0, this.racket.userData.headY, 0);
    return this.racket.localToWorld(out);
  };

  Athlete.prototype.setMode = function (m) { this.mode = m; if (m === 'pickup') this.pickupW = 0; };
  Athlete.prototype.tickModes = function (dt) {
    if (this.mode === 'pickup') { this.pickupW = Math.min(1, (this.pickupW || 0) + dt * 2.5); }
    else this.pickupW = Math.max(0, (this.pickupW || 0) - dt * 3);
  };
  Athlete.prototype.splitStep = function () { this.split = 1; };
  Athlete.prototype.resetFeet = function () { this.feet = null; };

  Athlete.prototype.dispose = function () {
    this.root.traverse(function (o) {
      if (o.geometry) o.geometry.dispose();
      if (o.material) { if (o.material.map) o.material.map.dispose(); o.material.dispose(); }
    });
  };

  root.BMAthlete = {
    Athlete: Athlete, defaultAppearance: defaultAppearance,
    SKIN_TONES: SKIN_TONES, HAIR_COLORS: HAIR_COLORS, HAIR_STYLES: HAIR_STYLES, JERSEYS: JERSEYS, SHORTS: SHORTS,
    SHOES: SHOES, SOCKS: SOCKS, BANDS: BANDS, ACCESSORIES: ACCESSORIES, STROKES: STROKES
  };
})(typeof self !== 'undefined' ? self : this);
