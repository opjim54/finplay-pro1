// War Land 3D - Precision Skeletal Animation Retargeting & State Machine System (v6.0)
// Fixes mislabeled/corrupt source clips, stabilizes Hips yaw & A-pose->T-pose shoulder
// calibration, synthesizes clean upright clips for PARACHUTE/SKYDIVE/FALL/RELOAD/GRENADE/
// CROUCH_IDLE/HIT/LAND, and guarantees 1:1 movement-to-animation fidelity.

class AnimationSystem {
    constructor() {
        this.mixers = new WeakMap();
        this.actions = new WeakMap();
        this.currentStates = new WeakMap();
        this.actionLocks = new WeakMap(); // { state, until }
        this.retargetCache = new Map();   // skeletonSignature -> { stateName: AnimationClip }

        // Source skeleton rest-pose reference extracted from anims_combat_pack.glb
        this.sourceRestData = null;

        // Complete State Machine Configuration
        this.states = {
            // LOCOMOTION (Armed + Unarmed distinct natural animations!)
            IDLE:                { priority: 0, loop: true,  blendIn: 0.20, timeScale: 1.0 },
            UNARMED_IDLE:        { priority: 0, loop: true,  blendIn: 0.20, timeScale: 1.0 },
            WALK:                { priority: 1, loop: true,  blendIn: 0.16, timeScale: 1.0,  refSpeed: 4.6 },
            UNARMED_WALK:        { priority: 1, loop: true,  blendIn: 0.16, timeScale: 1.0,  refSpeed: 4.6 },
            WALK_BACK:           { priority: 1, loop: true,  blendIn: 0.16, timeScale: 1.0,  refSpeed: 4.0 },
            WALK_LEFT:           { priority: 1, loop: true,  blendIn: 0.16, timeScale: 1.0,  refSpeed: 4.2 },
            WALK_RIGHT:          { priority: 1, loop: true,  blendIn: 0.16, timeScale: 1.0,  refSpeed: 4.2 },
            RUN:                 { priority: 2, loop: true,  blendIn: 0.14, timeScale: 1.05, refSpeed: 7.5 },
            UNARMED_RUN:         { priority: 2, loop: true,  blendIn: 0.14, timeScale: 1.08, refSpeed: 7.4 },
            ARMED_RUN:           { priority: 2, loop: true,  blendIn: 0.14, timeScale: 1.06, refSpeed: 7.5 },
            SPRINT:              { priority: 3, loop: true,  blendIn: 0.12, timeScale: 1.25, refSpeed: 11.4 },
            UNARMED_SPRINT:      { priority: 3, loop: true,  blendIn: 0.12, timeScale: 1.18, refSpeed: 11.2 },
            ARMED_SPRINT:        { priority: 3, loop: true,  blendIn: 0.12, timeScale: 1.16, refSpeed: 11.2 },
            // AIRBORNE
            JUMP:                { priority: 5, loop: false, blendIn: 0.08, timeScale: 1.15 },
            JUMP_BACK:           { priority: 5, loop: false, blendIn: 0.08, timeScale: 1.05 },
            FALL:                { priority: 4, loop: true,  blendIn: 0.14, timeScale: 1.0 },
            LAND:                { priority: 5, loop: false, blendIn: 0.06, timeScale: 1.2 },
            // POSTURE (Grounded tactical crouch & prone!)
            CROUCH_IDLE:         { priority: 2, loop: true,  blendIn: 0.16, timeScale: 1.0 },
            UNARMED_CROUCH_IDLE: { priority: 2, loop: true,  blendIn: 0.16, timeScale: 1.0 },
            CROUCH_WALK:         { priority: 3, loop: true,  blendIn: 0.14, timeScale: 1.05, refSpeed: 3.8 },
            UNARMED_CROUCH_WALK: { priority: 3, loop: true,  blendIn: 0.14, timeScale: 1.05, refSpeed: 3.8 },
            PRONE_IDLE:          { priority: 2, loop: true,  blendIn: 0.18, timeScale: 0.02 },
            PRONE_MOVE:          { priority: 3, loop: true,  blendIn: 0.16, timeScale: 1.1,  refSpeed: 2.1 },
            PRONE_FIRE:          { priority: 7, loop: true,  blendIn: 0.06, timeScale: 1.2 },
            // SLIDING & VAULTING
            SLIDE:               { priority: 6, loop: false, blendIn: 0.08, timeScale: 1.1 },
            SLIDE_LOOP:          { priority: 6, loop: true,  blendIn: 0.08, timeScale: 1.0 },
            WALL_CLIMB:          { priority: 6, loop: true,  blendIn: 0.12, timeScale: 1.1 },
            // COMBAT
            AIM_IDLE:          { priority: 4, loop: true,  blendIn: 0.12, timeScale: 0.85 },
            FIRE:              { priority: 7, loop: true,  blendIn: 0.05, timeScale: 1.35 },
            RELOAD:            { priority: 6, loop: false, blendIn: 0.10, timeScale: 1.0 },
            GRENADE_THROW:     { priority: 7, loop: false, blendIn: 0.08, timeScale: 1.15 },
            // HIT / DEATH
            HIT:               { priority: 8, loop: false, blendIn: 0.04, timeScale: 1.0 },
            DEATH:             { priority: 9, loop: false, blendIn: 0.10, timeScale: 1.0 },
            DEATH_PRONE:       { priority: 9, loop: false, blendIn: 0.10, timeScale: 1.0 },
            // SWIMMING & AERIAL DEPLOYMENT
            SWIM:              { priority: 3, loop: true,  blendIn: 0.22, timeScale: 1.1 },
            SWIM_IDLE:         { priority: 3, loop: true,  blendIn: 0.22, timeScale: 0.9 },
            SKYDIVE:           { priority: 4, loop: true,  blendIn: 0.16, timeScale: 1.0 },
            PARACHUTE:         { priority: 4, loop: true,  blendIn: 0.18, timeScale: 1.0 },
            // EXPRESSIVE EMOTES (distinct per-emote skeletal animations!)
            EMOTE_WAVE:        { priority: 5, loop: true,  blendIn: 0.14, timeScale: 1.0 },
            EMOTE_HEART:       { priority: 5, loop: true,  blendIn: 0.14, timeScale: 1.0 },
            EMOTE_LAUGH:       { priority: 5, loop: true,  blendIn: 0.14, timeScale: 1.0 },
            EMOTE_DANCE:       { priority: 5, loop: true,  blendIn: 0.14, timeScale: 1.0 }
        };

        // Verified clean clip mappings from anims_combat_pack.glb.
        // NOTE: Source 'sprint' (yaw -155deg floor dive) & 'throw_grenade' (prone 0.13m) are
        // intentionally excluded — SPRINT uses clean fast 'run', and RELOAD/GRENADE_THROW/
        // PARACHUTE/SKYDIVE/FALL/CROUCH_IDLE/HIT/LAND use precision synthetic bone clips!
        this.animNameMap = {
            IDLE:          ['idle', 'rifle aiming idle', 'standing idle'],
            WALK:          ['walk', 'walking', 'rifle walk'],
            WALK_BACK:     ['walk_backwards', 'walking backwards'],
            WALK_LEFT:     ['strafe_left', 'strafe left'],
            WALK_RIGHT:    ['strafe_right', 'strafe right'],
            RUN:           ['run', 'running', 'rifle run'],
            SPRINT:        ['run', 'running', 'walk'],
            JUMP:          ['jump', 'jump_forward', 'jumping'],
            JUMP_BACK:     ['jump_backward', 'jump'],
            CROUCH_WALK:   ['crouch_walk', 'crouch walk'],
            PRONE_IDLE:    ['prone_fire', 'prone_forward'],
            PRONE_MOVE:    ['prone_forward', 'prone move'],
            PRONE_FIRE:    ['prone_fire', 'fire'],
            SLIDE:         ['slide'],
            SLIDE_LOOP:    ['slide'],
            WALL_CLIMB:    ['wall_climb', 'climb'],
            AIM_IDLE:      ['idle', 'rifle aiming idle'],
            FIRE:          ['fire', 'firing rifle'],
            DEATH:         ['death', 'standing death backward 01'],
            DEATH_PRONE:   ['death_prone', 'prone death', 'death'],
            SWIM:          ['swim', 'swimming'],
            SWIM_IDLE:     ['swim_idle', 'treading water', 'swim']
        };

        // Upright states whose Hips yaw should be normalized toward straight-ahead (+Z)
        // so rifle-aim Mixamo clips (-40deg to -65deg twist) align naturally with movement.
        this.yawNormalizeStates = new Set([
            'IDLE', 'WALK', 'WALK_BACK', 'WALK_LEFT', 'WALK_RIGHT',
            'RUN', 'SPRINT', 'CROUCH_WALK', 'AIM_IDLE', 'FIRE'
        ]);

        // States generated directly via clean model-space synthetic bone tracks
        this.syntheticStates = new Set([
            'PARACHUTE', 'SKYDIVE', 'FALL', 'LAND',
            'UNARMED_IDLE', 'UNARMED_WALK', 'UNARMED_RUN', 'UNARMED_SPRINT',
            'ARMED_RUN', 'ARMED_SPRINT',
            'CROUCH_IDLE', 'UNARMED_CROUCH_IDLE', 'CROUCH_WALK', 'UNARMED_CROUCH_WALK',
            'RELOAD', 'GRENADE_THROW', 'HIT',
            'EMOTE_WAVE', 'EMOTE_HEART', 'EMOTE_LAUGH', 'EMOTE_DANCE'
        ]);

        this.clips = {};
        this.isReady = false;
        this.registeredCharacters = new Set();
    }

    _normalizeBoneKey(name) {
        if (!name) return '';
        let clean = String(name).trim();
        clean = clean.replace(/^mixamorig[:_]?/i, '');
        return clean.toLowerCase();
    }

    _extractRestSkeleton(rootNode) {
        if (!rootNode) return null;

        const savedRestPoses = rootNode.userData && rootNode.userData.restBonePoses;
        const restoreAfter = [];
        if (savedRestPoses) {
            rootNode.traverse((n) => {
                if (n.isBone && savedRestPoses.has(n.name)) {
                    const saved = savedRestPoses.get(n.name);
                    restoreAfter.push({
                        node: n,
                        pos: n.position.clone(),
                        quat: n.quaternion.clone(),
                        scale: n.scale.clone()
                    });
                    n.position.copy(saved.pos);
                    n.quaternion.copy(saved.quat);
                    n.scale.copy(saved.scale);
                }
            });
        }

        rootNode.updateMatrixWorld(true);

        const rootWorldQuat = new THREE.Quaternion();
        const rootWorldPos = new THREE.Vector3();
        const rootWorldScale = new THREE.Vector3();
        rootNode.matrixWorld.decompose(rootWorldPos, rootWorldQuat, rootWorldScale);
        const invRootQuat = rootWorldQuat.clone().invert();
        const invRootMat = rootNode.matrixWorld.clone().invert();

        const bonesByKey = new Map();
        const boneWorldPos = new Map();
        const tmpMat = new THREE.Matrix4();
        const tmpPos = new THREE.Vector3();
        const tmpQuat = new THREE.Quaternion();
        const tmpScale = new THREE.Vector3();
        const parentQuat = new THREE.Quaternion();
        const parentScale = new THREE.Vector3();
        const parentPos = new THREE.Vector3();

        rootNode.traverse((n) => {
            if (!n.isBone && !n.name.toLowerCase().includes('hips')) return;
            const key = this._normalizeBoneKey(n.name);
            if (!key || bonesByKey.has(key)) return;

            tmpMat.multiplyMatrices(invRootMat, n.matrixWorld);
            tmpMat.decompose(tmpPos, tmpQuat, tmpScale);

            if (n.parent) {
                tmpMat.multiplyMatrices(invRootMat, n.parent.matrixWorld);
                tmpMat.decompose(parentPos, parentQuat, parentScale);
            } else {
                parentPos.set(0, 0, 0);
                parentQuat.identity();
                parentScale.set(1, 1, 1);
            }

            bonesByKey.set(key, {
                name: n.name,
                key,
                localPos: n.position.clone(),
                localQuat: n.quaternion.clone().normalize(),
                localScale: n.scale.clone(),
                modelPos: tmpPos.clone(),
                modelQuat: tmpQuat.clone().normalize(),
                parentModelQuat: parentQuat.clone().normalize(),
                parentModelScale: parentScale.clone()
            });
            boneWorldPos.set(key, tmpPos.clone());
        });

        for (const entry of restoreAfter) {
            entry.node.position.copy(entry.pos);
            entry.node.quaternion.copy(entry.quat);
            entry.node.scale.copy(entry.scale);
        }
        if (restoreAfter.length > 0) rootNode.updateMatrixWorld(true);

        const hipsInfo = bonesByKey.get('hips');
        let hipsHeight = 1.0;
        if (hipsInfo) {
            const leftFoot = boneWorldPos.get('lefttoebase') || boneWorldPos.get('leftfoot');
            const rightFoot = boneWorldPos.get('righttoebase') || boneWorldPos.get('rightfoot');
            if (leftFoot && rightFoot) {
                const footY = Math.min(leftFoot.y, rightFoot.y);
                const dy = Math.abs(hipsInfo.modelPos.y - footY);
                if (dy > 0.0001) hipsHeight = dy;
            } else if (Math.abs(hipsInfo.modelPos.y) > 0.0001) {
                hipsHeight = Math.abs(hipsInfo.modelPos.y);
            }
            hipsInfo.localRestLen = hipsInfo.localPos.length();
        }

        const armVectors = {};
        const computeLimbDir = (startKey, endKey) => {
            const a = boneWorldPos.get(startKey);
            const b = boneWorldPos.get(endKey);
            if (!a || !b) return null;
            const v = b.clone().sub(a);
            if (v.lengthSq() < 1e-8) return null;
            return v.normalize();
        };
        armVectors.leftarm = computeLimbDir('leftarm', 'leftforearm');
        armVectors.rightarm = computeLimbDir('rightarm', 'rightforearm');

        return {
            bonesByKey,
            hipsHeight,
            armVectors,
            invRootQuat
        };
    }

    loadAnimationsFromGLB(gltfAnimations, sourceScene = null) {
        if (!gltfAnimations || gltfAnimations.length === 0) return;

        if (sourceScene) {
            this.sourceRestData = this._extractRestSkeleton(sourceScene);
            if (this.sourceRestData) {
                console.log(
                    `[AnimSystem] Captured source rest skeleton (${this.sourceRestData.bonesByKey.size} bones, hipsH=${this.sourceRestData.hipsHeight.toFixed(4)}).`
                );
            }
        }

        const clipByName = {};
        for (const clip of gltfAnimations) {
            const normalName = clip.name.toLowerCase().trim();
            clipByName[normalName] = clip;
            clipByName[clip.name] = clip;
        }

        for (const [state, candidates] of Object.entries(this.animNameMap)) {
            for (const candidateName of candidates) {
                const lower = candidateName.toLowerCase().trim();
                const found = clipByName[lower] || clipByName[candidateName];
                if (found) {
                    this.clips[state] = found.clone();
                    this.clips[state].name = state;
                    break;
                }
            }
        }

        const fallbacks = {
            WALK:        this.clips.RUN || this.clips.IDLE,
            RUN:         this.clips.WALK || this.clips.IDLE,
            SPRINT:      this.clips.RUN || this.clips.WALK,
            WALK_BACK:   this.clips.WALK,
            WALK_LEFT:   this.clips.WALK,
            WALK_RIGHT:  this.clips.WALK,
            CROUCH_WALK: this.clips.WALK,
            PRONE_IDLE:  this.clips.PRONE_FIRE || this.clips.PRONE_MOVE,
            PRONE_MOVE:  this.clips.CROUCH_WALK || this.clips.WALK,
            PRONE_FIRE:  this.clips.PRONE_IDLE || this.clips.FIRE,
            SLIDE:       this.clips.RUN || this.clips.WALK,
            SLIDE_LOOP:  this.clips.SLIDE,
            AIM_IDLE:    this.clips.IDLE,
            FIRE:        this.clips.IDLE,
            SWIM:        this.clips.IDLE,
            SWIM_IDLE:   this.clips.SWIM || this.clips.IDLE,
            DEATH_PRONE: this.clips.DEATH
        };

        for (const [state, clip] of Object.entries(fallbacks)) {
            if (!this.clips[state] && clip) {
                this.clips[state] = clip.clone();
                this.clips[state].name = state;
            }
        }

        this.retargetCache.clear();
        this.isReady = Object.keys(this.clips).length > 0;
        console.log(`[AnimSystem] Ready: ${Object.keys(this.clips).length} verified GLB clips + ${this.syntheticStates.size} synthetic tactical clips.`);

        for (const charMesh of this.registeredCharacters) {
            this.rebindCharacter(charMesh);
        }
    }

    _findRigRoot(characterMesh) {
        if (!characterMesh) return null;
        if (characterMesh.userData && characterMesh.userData.restBonePoses) return characterMesh;
        for (const child of characterMesh.children) {
            if (child.userData && child.userData.restBonePoses) return child;
        }
        return characterMesh;
    }

    // Applies a model-space Euler delta (rx, ry, rz in target character coordinates where +Z=front, +Y=up, +X=left)
    // onto a target bone cleanly without axis inversion or twist artifacts!
    _modelEulerToBoneQuat(mapping, rx, ry, rz) {
        const qDelta = new THREE.Quaternion().setFromEuler(new THREE.Euler(rx, ry, rz, 'YXZ'));
        const invParentQ = mapping.tgt.parentModelQuat.clone().invert();
        const qTgt = invParentQ
            .multiply(qDelta)
            .multiply(mapping.tgt.parentModelQuat)
            .multiply(mapping.tgt.localQuat)
            .normalize();
        return qTgt;
    }

    // Builds clean, anatomically exact synthetic AnimationClips for states that lacked clean Mixamo clips
    // (PARACHUTE holding risers, SKYDIVE spread-eagle, FALL drop, CROUCH_IDLE, RELOAD, GRENADE_THROW, HIT, LAND)
    _buildSyntheticClips(boneMap, targetRest) {
        const hipsH = Math.max(0.25, targetRest.hipsHeight);
        const makeClip = (name, duration, times, keyframeSpec) => {
            const tracks = [];
            const keys = Object.keys(keyframeSpec);
            for (const boneKey of keys) {
                const mapping = boneMap.get(boneKey);
                if (!mapping) continue;
                const frames = keyframeSpec[boneKey];
                if (!frames || frames.length !== times.length) continue;

                // Optional hips Y offset track
                if (boneKey === 'hips' && frames[0].dy !== undefined) {
                    const posVals = new Float32Array(times.length * 3);
                    const invParentQ = mapping.tgt.parentModelQuat.clone().invert();
                    const parentScaleY = Math.max(0.001, Math.abs(mapping.tgt.parentModelScale.y));
                    const restPos = mapping.tgt.localPos;
                    const vDelta = new THREE.Vector3();
                    for (let i = 0; i < times.length; i++) {
                        const dy = (frames[i].dy || 0) * hipsH;
                        vDelta.set(0, dy / parentScaleY, 0).applyQuaternion(invParentQ);
                        posVals[i * 3]     = restPos.x + vDelta.x;
                        posVals[i * 3 + 1] = restPos.y + vDelta.y;
                        posVals[i * 3 + 2] = restPos.z + vDelta.z;
                    }
                    tracks.push(new THREE.VectorKeyframeTrack(`${mapping.tgtName}.position`, times.slice(), posVals));
                }

                const quatVals = new Float32Array(times.length * 4);
                const qPrev = new THREE.Quaternion();
                for (let i = 0; i < times.length; i++) {
                    const f = frames[i];
                    const q = this._modelEulerToBoneQuat(mapping, f.rx || 0, f.ry || 0, f.rz || 0);
                    if (i > 0 && qPrev.dot(q) < 0) q.set(-q.x, -q.y, -q.z, -q.w);
                    qPrev.copy(q);
                    quatVals[i * 4]     = q.x;
                    quatVals[i * 4 + 1] = q.y;
                    quatVals[i * 4 + 2] = q.z;
                    quatVals[i * 4 + 3] = q.w;
                }
                tracks.push(new THREE.QuaternionKeyframeTrack(`${mapping.tgtName}.quaternion`, times.slice(), quatVals));
            }
            return new THREE.AnimationClip(name, duration, tracks);
        };

        const out = {};

        // 1. PARACHUTE: Upright hanging in harness, BOTH arms raised overhead gripping risers, gentle leg sway!
        // Remember target model is in A-pose (+X = left arm down ~53deg, -X = right arm down ~53deg).
        // Rotating LeftArm by +Z (~+1.95 rad) lifts it straight UP overhead; RightArm by -Z (~-1.95 rad) lifts it UP!
        out.PARACHUTE = makeClip('PARACHUTE', 1.6, [0, 0.8, 1.6], {
            hips:         [{ rx: 0.06, rz: -0.04, dy: 0 }, { rx: 0.08, rz: 0.04, dy: 0.02 }, { rx: 0.06, rz: -0.04, dy: 0 }],
            spine:        [{ rx: 0.04 }, { rx: 0.06 }, { rx: 0.04 }],
            spine1:       [{ rx: -0.04 }, { rx: -0.02 }, { rx: -0.04 }],
            head:         [{ rx: 0.14 }, { rx: 0.10 }, { rx: 0.14 }],
            leftarm:      [{ rx: -0.35, rz: 1.98 }, { rx: -0.32, rz: 2.02 }, { rx: -0.35, rz: 1.98 }],
            leftforearm:  [{ rx: -0.28, rz: 0.18 }, { rx: -0.24, rz: 0.16 }, { rx: -0.28, rz: 0.18 }],
            rightarm:     [{ rx: -0.35, rz: -1.98 }, { rx: -0.32, rz: -2.02 }, { rx: -0.35, rz: -1.98 }],
            rightforearm: [{ rx: -0.28, rz: -0.18 }, { rx: -0.24, rz: -0.16 }, { rx: -0.28, rz: -0.18 }],
            leftupleg:    [{ rx: -0.22, rz: 0.06 }, { rx: -0.10, rz: 0.04 }, { rx: -0.22, rz: 0.06 }],
            leftleg:      [{ rx: 0.42 }, { rx: 0.28 }, { rx: 0.42 }],
            rightupleg:   [{ rx: -0.12, rz: -0.06 }, { rx: -0.24, rz: -0.04 }, { rx: -0.12, rz: -0.06 }],
            rightleg:     [{ rx: 0.30 }, { rx: 0.46 }, { rx: 0.30 }]
        });

        // 2. SKYDIVE: Spread-eagle arched freefall dive with crisp wind flutter
        out.SKYDIVE = makeClip('SKYDIVE', 0.9, [0, 0.45, 0.9], {
            hips:         [{ rx: 0.35, dy: 0 }, { rx: 0.38, dy: 0 }, { rx: 0.35, dy: 0 }],
            spine:        [{ rx: -0.18 }, { rx: -0.22 }, { rx: -0.18 }],
            spine2:       [{ rx: -0.18 }, { rx: -0.22 }, { rx: -0.18 }],
            head:         [{ rx: -0.45 }, { rx: -0.42 }, { rx: -0.45 }],
            leftarm:      [{ rx: -0.25, rz: 0.78 }, { rx: -0.32, rz: 0.88 }, { rx: -0.25, rz: 0.78 }],
            leftforearm:  [{ rx: -0.65, ry: 0.25 }, { rx: -0.58, ry: 0.25 }, { rx: -0.65, ry: 0.25 }],
            rightarm:     [{ rx: -0.25, rz: -0.78 }, { rx: -0.32, rz: -0.88 }, { rx: -0.25, rz: -0.78 }],
            rightforearm: [{ rx: -0.65, ry: -0.25 }, { rx: -0.58, ry: -0.25 }, { rx: -0.65, ry: -0.25 }],
            leftupleg:    [{ rx: 0.22, rz: 0.20 }, { rx: 0.28, rz: 0.24 }, { rx: 0.22, rz: 0.20 }],
            leftleg:      [{ rx: 0.72 }, { rx: 0.84 }, { rx: 0.72 }],
            rightupleg:   [{ rx: 0.28, rz: -0.20 }, { rx: 0.22, rz: -0.24 }, { rx: 0.28, rz: -0.20 }],
            rightleg:     [{ rx: 0.84 }, { rx: 0.72 }, { rx: 0.84 }]
        });

        // 3. FALL: Athletic mid-air drop (arms balanced, legs braced — NEVER jump_backward!)
        out.FALL = makeClip('FALL', 0.8, [0, 0.4, 0.8], {
            hips:         [{ rx: 0.08, dy: 0 }, { rx: 0.12, dy: 0 }, { rx: 0.08, dy: 0 }],
            spine1:       [{ rx: 0.10 }, { rx: 0.14 }, { rx: 0.10 }],
            head:         [{ rx: 0.08 }, { rx: 0.10 }, { rx: 0.08 }],
            leftarm:      [{ rx: -0.55, rz: 0.48 }, { rx: -0.48, rz: 0.56 }, { rx: -0.55, rz: 0.48 }],
            leftforearm:  [{ rx: -0.68 }, { rx: -0.62 }, { rx: -0.68 }],
            rightarm:     [{ rx: -0.45, rz: -0.48 }, { rx: -0.52, rz: -0.56 }, { rx: -0.45, rz: -0.48 }],
            rightforearm: [{ rx: -0.62 }, { rx: -0.68 }, { rx: -0.62 }],
            leftupleg:    [{ rx: -0.52, rz: 0.06 }, { rx: -0.44, rz: 0.08 }, { rx: -0.52, rz: 0.06 }],
            leftleg:      [{ rx: 0.88 }, { rx: 0.78 }, { rx: 0.88 }],
            rightupleg:   [{ rx: -0.26, rz: -0.06 }, { rx: -0.34, rz: -0.08 }, { rx: -0.26, rz: -0.06 }],
            rightleg:     [{ rx: 0.56 }, { rx: 0.66 }, { rx: 0.56 }]
        });

        // 4. LAND: Quick athletic knee-absorption crouch & recover (0.28s)
        out.LAND = makeClip('LAND', 0.28, [0, 0.11, 0.28], {
            hips:         [{ rx: 0.06, dy: -0.04 }, { rx: 0.18, dy: -0.22 }, { rx: 0.02, dy: 0 }],
            spine:        [{ rx: 0.08 }, { rx: 0.16 }, { rx: 0.02 }],
            leftupleg:    [{ rx: -0.25 }, { rx: -0.62 }, { rx: -0.05 }],
            leftleg:      [{ rx: 0.45 }, { rx: 1.05 }, { rx: 0.08 }],
            rightupleg:   [{ rx: -0.20 }, { rx: -0.58 }, { rx: -0.05 }],
            rightleg:     [{ rx: 0.40 }, { rx: 1.00 }, { rx: 0.08 }],
            leftarm:      [{ rx: -0.35, rz: 0.25 }, { rx: -0.55, rz: 0.35 }, { rx: -0.20, rz: 0.08 }],
            rightarm:     [{ rx: -0.35, rz: -0.25 }, { rx: -0.55, rz: -0.35 }, { rx: -0.20, rz: -0.08 }]
        });

        // 5. UNARMED_IDLE: Relaxed athletic stance with natural arms at sides (NO invisible-gun hold!)
        out.UNARMED_IDLE = makeClip('UNARMED_IDLE', 2.2, [0, 1.1, 2.2], {
            hips:         [{ rx: 0.02, dy: 0 }, { rx: 0.03, dy: -0.012 }, { rx: 0.02, dy: 0 }],
            spine:        [{ rx: 0.02 }, { rx: 0.05 }, { rx: 0.02 }],
            spine2:       [{ rx: 0.01 }, { rx: 0.03 }, { rx: 0.01 }],
            head:         [{ rx: -0.02, ry: 0.02 }, { rx: -0.04, ry: -0.02 }, { rx: -0.02, ry: 0.02 }],
            leftarm:      [{ rx: 0.04, rz: 0.18 }, { rx: 0.07, rz: 0.21 }, { rx: 0.04, rz: 0.18 }],
            leftforearm:  [{ rx: -0.22 }, { rx: -0.26 }, { rx: -0.22 }],
            rightarm:     [{ rx: 0.04, rz: -0.18 }, { rx: 0.07, rz: -0.21 }, { rx: 0.04, rz: -0.18 }],
            rightforearm: [{ rx: -0.22 }, { rx: -0.26 }, { rx: -0.22 }],
            leftupleg:    [{ rx: -0.04, rz: 0.04 }, { rx: -0.05, rz: 0.04 }, { rx: -0.04, rz: 0.04 }],
            leftleg:      [{ rx: 0.08 }, { rx: 0.10 }, { rx: 0.08 }],
            rightupleg:   [{ rx: 0.03, rz: -0.04 }, { rx: 0.04, rz: -0.04 }, { rx: 0.03, rz: -0.04 }],
            rightleg:     [{ rx: 0.06 }, { rx: 0.08 }, { rx: 0.06 }]
        });

        // 5b. UNARMED_WALK: Natural 4-phase walk with opposite-to-legs arm swing
        out.UNARMED_WALK = makeClip('UNARMED_WALK', 0.92, [0, 0.23, 0.46, 0.69, 0.92], {
            hips:         [{ ry: 0.06, dy: -0.02 }, { ry: 0.0, dy: 0.015 }, { ry: -0.06, dy: -0.02 }, { ry: 0.0, dy: 0.015 }, { ry: 0.06, dy: -0.02 }],
            spine:        [{ rx: 0.05, ry: -0.05 }, { rx: 0.04, ry: 0.0 }, { rx: 0.05, ry: 0.05 }, { rx: 0.04, ry: 0.0 }, { rx: 0.05, ry: -0.05 }],
            head:         [{ rx: -0.04 }, { rx: -0.03 }, { rx: -0.04 }, { rx: -0.03 }, { rx: -0.04 }],
            leftupleg:    [{ rx: -0.44 }, { rx: 0.02 }, { rx: 0.34 }, { rx: -0.22 }, { rx: -0.44 }],
            leftleg:      [{ rx: 0.18 }, { rx: 0.12 }, { rx: 0.42 }, { rx: 0.62 }, { rx: 0.18 }],
            leftfoot:     [{ rx: 0.16 }, { rx: -0.06 }, { rx: -0.22 }, { rx: -0.18 }, { rx: 0.16 }],
            rightupleg:   [{ rx: 0.34 }, { rx: -0.22 }, { rx: -0.44 }, { rx: 0.02 }, { rx: 0.34 }],
            rightleg:     [{ rx: 0.42 }, { rx: 0.62 }, { rx: 0.18 }, { rx: 0.12 }, { rx: 0.42 }],
            rightfoot:    [{ rx: -0.22 }, { rx: -0.18 }, { rx: 0.16 }, { rx: -0.06 }, { rx: -0.22 }],
            leftarm:      [{ rx: 0.36, rz: 0.15 }, { rx: 0.02, rz: 0.14 }, { rx: -0.42, rz: 0.15 }, { rx: -0.04, rz: 0.14 }, { rx: 0.36, rz: 0.15 }],
            leftforearm:  [{ rx: -0.25 }, { rx: -0.35 }, { rx: -0.52 }, { rx: -0.35 }, { rx: -0.25 }],
            rightarm:     [{ rx: -0.42, rz: -0.15 }, { rx: -0.04, rz: -0.14 }, { rx: 0.36, rz: -0.15 }, { rx: 0.02, rz: -0.14 }, { rx: -0.42, rz: -0.15 }],
            rightforearm: [{ rx: -0.52 }, { rx: -0.35 }, { rx: -0.25 }, { rx: -0.35 }, { rx: -0.52 }]
        });

        // 5c. UNARMED_RUN: Energetic athletic run with dynamic pumping bent arms (ZERO frozen gun-hold!)
        out.UNARMED_RUN = makeClip('UNARMED_RUN', 0.68, [0, 0.17, 0.34, 0.51, 0.68], {
            hips:         [{ rx: 0.08, ry: 0.09, dy: -0.045 }, { rx: 0.06, ry: 0.0, dy: 0.025 }, { rx: 0.08, ry: -0.09, dy: -0.045 }, { rx: 0.06, ry: 0.0, dy: 0.025 }, { rx: 0.08, ry: 0.09, dy: -0.045 }],
            spine:        [{ rx: 0.12, ry: -0.09 }, { rx: 0.10, ry: 0.0 }, { rx: 0.12, ry: 0.09 }, { rx: 0.10, ry: 0.0 }, { rx: 0.12, ry: -0.09 }],
            spine2:       [{ rx: 0.06 }, { rx: 0.05 }, { rx: 0.06 }, { rx: 0.05 }, { rx: 0.06 }],
            head:         [{ rx: -0.14 }, { rx: -0.12 }, { rx: -0.14 }, { rx: -0.12 }, { rx: -0.14 }],
            leftupleg:    [{ rx: -0.78 }, { rx: -0.08 }, { rx: 0.56 }, { rx: -0.46 }, { rx: -0.78 }],
            leftleg:      [{ rx: 0.42 }, { rx: 0.25 }, { rx: 1.05 }, { rx: 1.18 }, { rx: 0.42 }],
            leftfoot:     [{ rx: 0.18 }, { rx: -0.10 }, { rx: -0.32 }, { rx: -0.28 }, { rx: 0.18 }],
            rightupleg:   [{ rx: 0.56 }, { rx: -0.46 }, { rx: -0.78 }, { rx: -0.08 }, { rx: 0.56 }],
            rightleg:     [{ rx: 1.05 }, { rx: 1.18 }, { rx: 0.42 }, { rx: 0.25 }, { rx: 1.05 }],
            rightfoot:    [{ rx: -0.32 }, { rx: -0.28 }, { rx: 0.18 }, { rx: -0.10 }, { rx: -0.32 }],
            leftarm:      [{ rx: 0.64, rz: 0.16 }, { rx: -0.06, rz: 0.14 }, { rx: -0.82, rz: 0.16 }, { rx: -0.08, rz: 0.14 }, { rx: 0.64, rz: 0.16 }],
            leftforearm:  [{ rx: -0.88 }, { rx: -1.02 }, { rx: -1.18 }, { rx: -1.00 }, { rx: -0.88 }],
            rightarm:     [{ rx: -0.82, rz: -0.16 }, { rx: -0.08, rz: -0.14 }, { rx: 0.64, rz: -0.16 }, { rx: -0.06, rz: -0.14 }, { rx: -0.82, rz: -0.16 }],
            rightforearm: [{ rx: -1.18 }, { rx: -1.00 }, { rx: -0.88 }, { rx: -1.02 }, { rx: -1.18 }]
        });

        // 5d. UNARMED_SPRINT: Full-speed explosive battle-royale sprint with pumping arms & athletic lean
        out.UNARMED_SPRINT = makeClip('UNARMED_SPRINT', 0.56, [0, 0.14, 0.28, 0.42, 0.56], {
            hips:         [{ rx: 0.12, ry: 0.12, dy: -0.06 }, { rx: 0.10, ry: 0.0, dy: 0.035 }, { rx: 0.12, ry: -0.12, dy: -0.06 }, { rx: 0.10, ry: 0.0, dy: 0.035 }, { rx: 0.12, ry: 0.12, dy: -0.06 }],
            spine:        [{ rx: 0.18, ry: -0.12 }, { rx: 0.16, ry: 0.0 }, { rx: 0.18, ry: 0.12 }, { rx: 0.16, ry: 0.0 }, { rx: 0.18, ry: -0.12 }],
            spine2:       [{ rx: 0.08 }, { rx: 0.07 }, { rx: 0.08 }, { rx: 0.07 }, { rx: 0.08 }],
            head:         [{ rx: -0.22 }, { rx: -0.20 }, { rx: -0.22 }, { rx: -0.20 }, { rx: -0.22 }],
            leftupleg:    [{ rx: -0.98 }, { rx: -0.12 }, { rx: 0.68 }, { rx: -0.58 }, { rx: -0.98 }],
            leftleg:      [{ rx: 0.48 }, { rx: 0.28 }, { rx: 1.28 }, { rx: 1.38 }, { rx: 0.48 }],
            leftfoot:     [{ rx: 0.20 }, { rx: -0.12 }, { rx: -0.38 }, { rx: -0.32 }, { rx: 0.20 }],
            rightupleg:   [{ rx: 0.68 }, { rx: -0.58 }, { rx: -0.98 }, { rx: -0.12 }, { rx: 0.68 }],
            rightleg:     [{ rx: 1.28 }, { rx: 1.38 }, { rx: 0.48 }, { rx: 0.28 }, { rx: 1.28 }],
            rightfoot:    [{ rx: -0.38 }, { rx: -0.32 }, { rx: 0.20 }, { rx: -0.12 }, { rx: -0.38 }],
            leftarm:      [{ rx: 0.82, rz: 0.18 }, { rx: -0.08, rz: 0.15 }, { rx: -0.98, rz: 0.18 }, { rx: -0.10, rz: 0.15 }, { rx: 0.82, rz: 0.18 }],
            leftforearm:  [{ rx: -1.02 }, { rx: -1.16 }, { rx: -1.32 }, { rx: -1.14 }, { rx: -1.02 }],
            rightarm:     [{ rx: -0.98, rz: -0.18 }, { rx: -0.10, rz: -0.15 }, { rx: 0.82, rz: -0.18 }, { rx: -0.08, rz: -0.15 }, { rx: -0.98, rz: -0.18 }],
            rightforearm: [{ rx: -1.32 }, { rx: -1.14 }, { rx: -1.02 }, { rx: -1.16 }, { rx: -1.32 }]
        });

        // 5e. ARMED_RUN: Tactical combat jog with low-ready diagonal rifle carry (fluid shoulder motion, not frozen aim!)
        out.ARMED_RUN = makeClip('ARMED_RUN', 0.68, [0, 0.17, 0.34, 0.51, 0.68], {
            hips:         [{ rx: 0.08, ry: 0.08, dy: -0.04 }, { rx: 0.06, ry: 0.0, dy: 0.02 }, { rx: 0.08, ry: -0.08, dy: -0.04 }, { rx: 0.06, ry: 0.0, dy: 0.02 }, { rx: 0.08, ry: 0.08, dy: -0.04 }],
            spine:        [{ rx: 0.11, ry: -0.06 }, { rx: 0.09, ry: 0.0 }, { rx: 0.11, ry: 0.06 }, { rx: 0.09, ry: 0.0 }, { rx: 0.11, ry: -0.06 }],
            head:         [{ rx: -0.12 }, { rx: -0.10 }, { rx: -0.12 }, { rx: -0.10 }, { rx: -0.12 }],
            leftupleg:    [{ rx: -0.74 }, { rx: -0.06 }, { rx: 0.52 }, { rx: -0.44 }, { rx: -0.74 }],
            leftleg:      [{ rx: 0.40 }, { rx: 0.22 }, { rx: 1.00 }, { rx: 1.12 }, { rx: 0.40 }],
            leftfoot:     [{ rx: 0.16 }, { rx: -0.08 }, { rx: -0.28 }, { rx: -0.24 }, { rx: 0.16 }],
            rightupleg:   [{ rx: 0.52 }, { rx: -0.44 }, { rx: -0.74 }, { rx: -0.06 }, { rx: 0.52 }],
            rightleg:     [{ rx: 1.00 }, { rx: 1.12 }, { rx: 0.40 }, { rx: 0.22 }, { rx: 1.00 }],
            rightfoot:    [{ rx: -0.28 }, { rx: -0.24 }, { rx: 0.16 }, { rx: -0.08 }, { rx: -0.28 }],
            // Diagonal across-chest low-ready carry pumping naturally with stride
            rightarm:     [{ rx: -0.52, ry: 0.26, rz: -0.22 }, { rx: -0.42, ry: 0.22, rz: -0.20 }, { rx: -0.34, ry: 0.18, rz: -0.18 }, { rx: -0.44, ry: 0.22, rz: -0.20 }, { rx: -0.52, ry: 0.26, rz: -0.22 }],
            rightforearm: [{ rx: -0.92, ry: 0.20 }, { rx: -0.84, ry: 0.18 }, { rx: -0.78, ry: 0.15 }, { rx: -0.85, ry: 0.18 }, { rx: -0.92, ry: 0.20 }],
            leftarm:      [{ rx: -0.60, ry: -0.42, rz: 0.24 }, { rx: -0.68, ry: -0.46, rz: 0.26 }, { rx: -0.74, ry: -0.48, rz: 0.28 }, { rx: -0.66, ry: -0.45, rz: 0.25 }, { rx: -0.60, ry: -0.42, rz: 0.24 }],
            leftforearm:  [{ rx: -0.86, ry: -0.24 }, { rx: -0.94, ry: -0.28 }, { rx: -0.98, ry: -0.30 }, { rx: -0.92, ry: -0.26 }, { rx: -0.86, ry: -0.24 }]
        });

        // 5f. ARMED_SPRINT: Aggressive full-speed rifle sprint (tactical across-chest carry with athletic pumping sway)
        out.ARMED_SPRINT = makeClip('ARMED_SPRINT', 0.56, [0, 0.14, 0.28, 0.42, 0.56], {
            hips:         [{ rx: 0.12, ry: 0.11, dy: -0.055 }, { rx: 0.10, ry: 0.0, dy: 0.03 }, { rx: 0.12, ry: -0.11, dy: -0.055 }, { rx: 0.10, ry: 0.0, dy: 0.03 }, { rx: 0.12, ry: 0.11, dy: -0.055 }],
            spine:        [{ rx: 0.18, ry: -0.10 }, { rx: 0.16, ry: 0.0 }, { rx: 0.18, ry: 0.10 }, { rx: 0.16, ry: 0.0 }, { rx: 0.18, ry: -0.10 }],
            spine2:       [{ rx: 0.07 }, { rx: 0.06 }, { rx: 0.07 }, { rx: 0.06 }, { rx: 0.07 }],
            head:         [{ rx: -0.20 }, { rx: -0.18 }, { rx: -0.20 }, { rx: -0.18 }, { rx: -0.20 }],
            leftupleg:    [{ rx: -0.94 }, { rx: -0.10 }, { rx: 0.64 }, { rx: -0.54 }, { rx: -0.94 }],
            leftleg:      [{ rx: 0.46 }, { rx: 0.26 }, { rx: 1.24 }, { rx: 1.32 }, { rx: 0.46 }],
            leftfoot:     [{ rx: 0.18 }, { rx: -0.10 }, { rx: -0.34 }, { rx: -0.30 }, { rx: 0.18 }],
            rightupleg:   [{ rx: 0.64 }, { rx: -0.54 }, { rx: -0.94 }, { rx: -0.10 }, { rx: 0.64 }],
            rightleg:     [{ rx: 1.24 }, { rx: 1.32 }, { rx: 0.46 }, { rx: 0.26 }, { rx: 1.24 }],
            rightfoot:    [{ rx: -0.34 }, { rx: -0.30 }, { rx: 0.18 }, { rx: -0.10 }, { rx: -0.34 }],
            rightarm:     [{ rx: -0.44, ry: 0.34, rz: -0.26 }, { rx: -0.34, ry: 0.28, rz: -0.22 }, { rx: -0.24, ry: 0.24, rz: -0.18 }, { rx: -0.36, ry: 0.30, rz: -0.22 }, { rx: -0.44, ry: 0.34, rz: -0.26 }],
            rightforearm: [{ rx: -1.04, ry: 0.26 }, { rx: -0.95, ry: 0.22 }, { rx: -0.88, ry: 0.18 }, { rx: -0.96, ry: 0.22 }, { rx: -1.04, ry: 0.26 }],
            leftarm:      [{ rx: -0.54, ry: -0.50, rz: 0.28 }, { rx: -0.64, ry: -0.54, rz: 0.30 }, { rx: -0.72, ry: -0.56, rz: 0.32 }, { rx: -0.62, ry: -0.52, rz: 0.29 }, { rx: -0.54, ry: -0.50, rz: 0.28 }],
            leftforearm:  [{ rx: -0.96, ry: -0.28 }, { rx: -1.06, ry: -0.32 }, { rx: -1.12, ry: -0.34 }, { rx: -1.04, ry: -0.30 }, { rx: -0.96, ry: -0.28 }]
        });

        // 5g. CROUCH_IDLE (Armed): Anatomically grounded tactical squat/crouch — boots flat on ground, crisp rifle hold
        out.CROUCH_IDLE = makeClip('CROUCH_IDLE', 1.8, [0, 0.9, 1.8], {
            hips:         [{ rx: 0.16, ry: 0.04, dy: -0.34 }, { rx: 0.18, ry: 0.04, dy: -0.355 }, { rx: 0.16, ry: 0.04, dy: -0.34 }],
            spine:        [{ rx: 0.16 }, { rx: 0.19 }, { rx: 0.16 }],
            spine2:       [{ rx: 0.08 }, { rx: 0.10 }, { rx: 0.08 }],
            head:         [{ rx: -0.24 }, { rx: -0.26 }, { rx: -0.24 }],
            leftarm:      [{ rx: -0.82, ry: -0.26, rz: 0.18 }, { rx: -0.84, ry: -0.26, rz: 0.18 }, { rx: -0.82, ry: -0.26, rz: 0.18 }],
            leftforearm:  [{ rx: -0.84, ry: -0.20 }, { rx: -0.86, ry: -0.20 }, { rx: -0.84, ry: -0.20 }],
            rightarm:     [{ rx: -0.86, ry: 0.18, rz: -0.16 }, { rx: -0.88, ry: 0.18, rz: -0.16 }, { rx: -0.86, ry: 0.18, rz: -0.16 }],
            rightforearm: [{ rx: -0.78, ry: 0.15 }, { rx: -0.80, ry: 0.15 }, { rx: -0.78, ry: 0.15 }],
            leftupleg:    [{ rx: -1.04, rz: 0.12 }, { rx: -1.06, rz: 0.12 }, { rx: -1.04, rz: 0.12 }],
            leftleg:      [{ rx: 1.82 }, { rx: 1.85 }, { rx: 1.82 }],
            leftfoot:     [{ rx: -0.76 }, { rx: -0.78 }, { rx: -0.76 }],
            rightupleg:   [{ rx: -0.92, rz: -0.12 }, { rx: -0.94, rz: -0.12 }, { rx: -0.92, rz: -0.12 }],
            rightleg:     [{ rx: 1.70 }, { rx: 1.73 }, { rx: 1.70 }],
            rightfoot:    [{ rx: -0.74 }, { rx: -0.76 }, { rx: -0.74 }]
        });

        // 5h. UNARMED_CROUCH_IDLE: Grounded athletic squat/crouch with hands relaxed near knees/sides (NO gun hold!)
        out.UNARMED_CROUCH_IDLE = makeClip('UNARMED_CROUCH_IDLE', 1.8, [0, 0.9, 1.8], {
            hips:         [{ rx: 0.16, dy: -0.34 }, { rx: 0.18, dy: -0.355 }, { rx: 0.16, dy: -0.34 }],
            spine:        [{ rx: 0.18 }, { rx: 0.21 }, { rx: 0.18 }],
            spine2:       [{ rx: 0.08 }, { rx: 0.10 }, { rx: 0.08 }],
            head:         [{ rx: -0.26 }, { rx: -0.28 }, { rx: -0.26 }],
            leftarm:      [{ rx: -0.24, rz: 0.22 }, { rx: -0.27, rz: 0.24 }, { rx: -0.24, rz: 0.22 }],
            leftforearm:  [{ rx: -0.64 }, { rx: -0.68 }, { rx: -0.64 }],
            rightarm:     [{ rx: -0.24, rz: -0.22 }, { rx: -0.27, rz: -0.24 }, { rx: -0.24, rz: -0.22 }],
            rightforearm: [{ rx: -0.64 }, { rx: -0.68 }, { rx: -0.64 }],
            leftupleg:    [{ rx: -1.04, rz: 0.12 }, { rx: -1.06, rz: 0.12 }, { rx: -1.04, rz: 0.12 }],
            leftleg:      [{ rx: 1.82 }, { rx: 1.85 }, { rx: 1.82 }],
            leftfoot:     [{ rx: -0.76 }, { rx: -0.78 }, { rx: -0.76 }],
            rightupleg:   [{ rx: -0.92, rz: -0.12 }, { rx: -0.94, rz: -0.12 }, { rx: -0.92, rz: -0.12 }],
            rightleg:     [{ rx: 1.70 }, { rx: 1.73 }, { rx: 1.70 }],
            rightfoot:    [{ rx: -0.74 }, { rx: -0.76 }, { rx: -0.74 }]
        });

        // 5i. CROUCH_WALK (Armed): Smooth stealth crouch-walk with grounded boots & steady low-ready rifle hold
        out.CROUCH_WALK = makeClip('CROUCH_WALK', 0.88, [0, 0.22, 0.44, 0.66, 0.88], {
            hips:         [{ rx: 0.18, ry: 0.07, dy: -0.34 }, { rx: 0.16, ry: 0.0, dy: -0.31 }, { rx: 0.18, ry: -0.07, dy: -0.34 }, { rx: 0.16, ry: 0.0, dy: -0.31 }, { rx: 0.18, ry: 0.07, dy: -0.34 }],
            spine:        [{ rx: 0.18, ry: -0.05 }, { rx: 0.16, ry: 0.0 }, { rx: 0.18, ry: 0.05 }, { rx: 0.16, ry: 0.0 }, { rx: 0.18, ry: -0.05 }],
            head:         [{ rx: -0.26 }, { rx: -0.24 }, { rx: -0.26 }, { rx: -0.24 }, { rx: -0.26 }],
            leftupleg:    [{ rx: -1.24, rz: 0.10 }, { rx: -0.96, rz: 0.10 }, { rx: -0.64, rz: 0.10 }, { rx: -1.04, rz: 0.10 }, { rx: -1.24, rz: 0.10 }],
            leftleg:      [{ rx: 1.62 }, { rx: 1.74 }, { rx: 1.68 }, { rx: 1.98 }, { rx: 1.62 }],
            leftfoot:     [{ rx: -0.42 }, { rx: -0.72 }, { rx: -0.92 }, { rx: -0.78 }, { rx: -0.42 }],
            rightupleg:   [{ rx: -0.64, rz: -0.10 }, { rx: -1.04, rz: -0.10 }, { rx: -1.24, rz: -0.10 }, { rx: -0.96, rz: -0.10 }, { rx: -0.64, rz: -0.10 }],
            rightleg:     [{ rx: 1.68 }, { rx: 1.98 }, { rx: 1.62 }, { rx: 1.74 }, { rx: 1.68 }],
            rightfoot:    [{ rx: -0.92 }, { rx: -0.78 }, { rx: -0.42 }, { rx: -0.72 }, { rx: -0.92 }],
            leftarm:      [{ rx: -0.82, ry: -0.26, rz: 0.18 }, { rx: -0.80, ry: -0.25, rz: 0.18 }, { rx: -0.84, ry: -0.27, rz: 0.18 }, { rx: -0.80, ry: -0.25, rz: 0.18 }, { rx: -0.82, ry: -0.26, rz: 0.18 }],
            leftforearm:  [{ rx: -0.84, ry: -0.20 }, { rx: -0.82, ry: -0.20 }, { rx: -0.86, ry: -0.20 }, { rx: -0.82, ry: -0.20 }, { rx: -0.84, ry: -0.20 }],
            rightarm:     [{ rx: -0.86, ry: 0.18, rz: -0.16 }, { rx: -0.84, ry: 0.18, rz: -0.16 }, { rx: -0.88, ry: 0.18, rz: -0.16 }, { rx: -0.84, ry: 0.18, rz: -0.16 }, { rx: -0.86, ry: 0.18, rz: -0.16 }],
            rightforearm: [{ rx: -0.78, ry: 0.15 }, { rx: -0.76, ry: 0.15 }, { rx: -0.80, ry: 0.15 }, { rx: -0.76, ry: 0.15 }, { rx: -0.78, ry: 0.15 }]
        });

        // 5j. UNARMED_CROUCH_WALK: Stealthy crouched walk with natural low balanced arm swing
        out.UNARMED_CROUCH_WALK = makeClip('UNARMED_CROUCH_WALK', 0.88, [0, 0.22, 0.44, 0.66, 0.88], {
            hips:         [{ rx: 0.18, ry: 0.07, dy: -0.34 }, { rx: 0.16, ry: 0.0, dy: -0.31 }, { rx: 0.18, ry: -0.07, dy: -0.34 }, { rx: 0.16, ry: 0.0, dy: -0.31 }, { rx: 0.18, ry: 0.07, dy: -0.34 }],
            spine:        [{ rx: 0.20, ry: -0.06 }, { rx: 0.18, ry: 0.0 }, { rx: 0.20, ry: 0.06 }, { rx: 0.18, ry: 0.0 }, { rx: 0.20, ry: -0.06 }],
            head:         [{ rx: -0.28 }, { rx: -0.26 }, { rx: -0.28 }, { rx: -0.26 }, { rx: -0.28 }],
            leftupleg:    [{ rx: -1.24, rz: 0.10 }, { rx: -0.96, rz: 0.10 }, { rx: -0.64, rz: 0.10 }, { rx: -1.04, rz: 0.10 }, { rx: -1.24, rz: 0.10 }],
            leftleg:      [{ rx: 1.62 }, { rx: 1.74 }, { rx: 1.68 }, { rx: 1.98 }, { rx: 1.62 }],
            leftfoot:     [{ rx: -0.42 }, { rx: -0.72 }, { rx: -0.92 }, { rx: -0.78 }, { rx: -0.42 }],
            rightupleg:   [{ rx: -0.64, rz: -0.10 }, { rx: -1.04, rz: -0.10 }, { rx: -1.24, rz: -0.10 }, { rx: -0.96, rz: -0.10 }, { rx: -0.64, rz: -0.10 }],
            rightleg:     [{ rx: 1.68 }, { rx: 1.98 }, { rx: 1.62 }, { rx: 1.74 }, { rx: 1.68 }],
            rightfoot:    [{ rx: -0.92 }, { rx: -0.78 }, { rx: -0.42 }, { rx: -0.72 }, { rx: -0.92 }],
            leftarm:      [{ rx: 0.12, rz: 0.22 }, { rx: -0.18, rz: 0.20 }, { rx: -0.44, rz: 0.22 }, { rx: -0.18, rz: 0.20 }, { rx: 0.12, rz: 0.22 }],
            leftforearm:  [{ rx: -0.58 }, { rx: -0.68 }, { rx: -0.76 }, { rx: -0.66 }, { rx: -0.58 }],
            rightarm:     [{ rx: -0.44, rz: -0.22 }, { rx: -0.18, rz: -0.20 }, { rx: 0.12, rz: -0.22 }, { rx: -0.18, rz: -0.20 }, { rx: -0.44, rz: -0.22 }],
            rightforearm: [{ rx: -0.76 }, { rx: -0.66 }, { rx: -0.58 }, { rx: -0.68 }, { rx: -0.76 }]
        });

        // 6. RELOAD: Upright tactical magazine swap (left hand pulls mag from belt -> inserts -> racks bolt)
        out.RELOAD = makeClip('RELOAD', 1.15, [0, 0.30, 0.65, 0.92, 1.15], {
            hips:         [{ rx: 0.04, dy: 0 }, { rx: 0.05, dy: -0.02 }, { rx: 0.05, dy: -0.02 }, { rx: 0.03, dy: 0 }, { rx: 0.04, dy: 0 }],
            spine1:       [{ rx: 0.06, ry: -0.08 }, { rx: 0.10, ry: -0.14 }, { rx: 0.08, ry: -0.10 }, { rx: 0.06, ry: -0.06 }, { rx: 0.06, ry: -0.08 }],
            rightarm:     [{ rx: -0.95, ry: 0.20, rz: -0.15 }, { rx: -0.82, ry: 0.28, rz: -0.25 }, { rx: -0.90, ry: 0.24, rz: -0.20 }, { rx: -0.96, ry: 0.18, rz: -0.15 }, { rx: -0.95, ry: 0.20, rz: -0.15 }],
            rightforearm: [{ rx: -0.75 }, { rx: -0.95 }, { rx: -0.85 }, { rx: -0.72 }, { rx: -0.75 }],
            leftarm:      [{ rx: -0.90, ry: -0.28, rz: 0.18 }, { rx: -0.22, ry: -0.15, rz: 0.08 }, { rx: -0.88, ry: -0.35, rz: 0.18 }, { rx: -1.05, ry: -0.20, rz: 0.24 }, { rx: -0.90, ry: -0.28, rz: 0.18 }],
            leftforearm:  [{ rx: -0.82 }, { rx: -0.55 }, { rx: -1.10 }, { rx: -0.68 }, { rx: -0.82 }],
            leftupleg:    [{ rx: -0.08 }, { rx: -0.10 }, { rx: -0.10 }, { rx: -0.08 }, { rx: -0.08 }],
            leftleg:      [{ rx: 0.14 }, { rx: 0.18 }, { rx: 0.18 }, { rx: 0.14 }, { rx: 0.14 }],
            rightupleg:   [{ rx: 0.08 }, { rx: 0.08 }, { rx: 0.08 }, { rx: 0.08 }, { rx: 0.08 }],
            rightleg:     [{ rx: 0.10 }, { rx: 0.12 }, { rx: 0.12 }, { rx: 0.10 }, { rx: 0.10 }]
        });

        // 7. GRENADE_THROW: Crisp upright overhand throw (windup -> snap release -> follow-through)
        out.GRENADE_THROW = makeClip('GRENADE_THROW', 0.72, [0, 0.24, 0.44, 0.72], {
            hips:         [{ rx: 0.04, ry: 0, dy: 0 }, { rx: 0.02, ry: -0.35, dy: -0.02 }, { rx: 0.14, ry: 0.30, dy: -0.04 }, { rx: 0.04, ry: 0, dy: 0 }],
            spine1:       [{ rx: 0.04, ry: 0 }, { rx: -0.12, ry: -0.38 }, { rx: 0.22, ry: 0.35 }, { rx: 0.04, ry: 0 }],
            rightarm:     [{ rx: -0.65, rz: -0.25 }, { rx: -2.25, ry: -0.35, rz: -0.65 }, { rx: -1.10, ry: 0.45, rz: -0.18 }, { rx: -0.65, rz: -0.20 }],
            rightforearm: [{ rx: -0.85 }, { rx: -1.25 }, { rx: -0.25 }, { rx: -0.65 }],
            leftarm:      [{ rx: -0.60, rz: 0.22 }, { rx: -1.05, ry: -0.25, rz: 0.45 }, { rx: 0.25, rz: 0.30 }, { rx: -0.60, rz: 0.22 }],
            leftforearm:  [{ rx: -0.60 }, { rx: -0.45 }, { rx: -0.75 }, { rx: -0.60 }],
            leftupleg:    [{ rx: -0.12 }, { rx: -0.28 }, { rx: -0.34 }, { rx: -0.10 }],
            leftleg:      [{ rx: 0.20 }, { rx: 0.38 }, { rx: 0.48 }, { rx: 0.16 }],
            rightupleg:   [{ rx: 0.10 }, { rx: 0.25 }, { rx: 0.32 }, { rx: 0.08 }],
            rightleg:     [{ rx: 0.16 }, { rx: 0.30 }, { rx: 0.36 }, { rx: 0.14 }]
        });

        // 8. HIT: Subtle upper-body recoil flinch (0.24s, NEVER jumps backward!)
        out.HIT = makeClip('HIT', 0.24, [0, 0.08, 0.24], {
            spine:        [{ rx: 0, ry: 0 }, { rx: -0.20, ry: 0.14 }, { rx: 0, ry: 0 }],
            spine2:       [{ rx: 0, ry: 0 }, { rx: -0.18, ry: 0.12 }, { rx: 0, ry: 0 }],
            head:         [{ rx: 0 }, { rx: -0.24 }, { rx: 0 }]
        });

        // 9. EMOTE_WAVE: Friendly high right-arm wave side-to-side, left hand relaxed on hip, cheerful head tilt!
        out.EMOTE_WAVE = makeClip('EMOTE_WAVE', 1.2, [0, 0.3, 0.6, 0.9, 1.2], {
            hips:         [{ ry: 0.08, dy: 0 }, { ry: 0.05, dy: 0.01 }, { ry: 0.10, dy: 0 }, { ry: 0.05, dy: 0.01 }, { ry: 0.08, dy: 0 }],
            spine1:       [{ rz: -0.05 }, { rz: -0.09 }, { rz: -0.03 }, { rz: -0.09 }, { rz: -0.05 }],
            head:         [{ rx: -0.05, rz: 0.12 }, { rx: -0.08, rz: 0.18 }, { rx: -0.04, rz: 0.08 }, { rx: -0.08, rz: 0.18 }, { rx: -0.05, rz: 0.12 }],
            rightarm:     [{ rx: -0.22, rz: -2.05 }, { rx: -0.18, rz: -2.28 }, { rx: -0.22, rz: -1.82 }, { rx: -0.18, rz: -2.28 }, { rx: -0.22, rz: -2.05 }],
            rightforearm: [{ rx: -0.25, rz: -0.28 }, { rx: -0.22, rz: -0.58 }, { rx: -0.25, rz: 0.12 }, { rx: -0.22, rz: -0.58 }, { rx: -0.25, rz: -0.28 }],
            leftarm:      [{ rx: -0.12, rz: 0.28 }, { rx: -0.12, rz: 0.30 }, { rx: -0.12, rz: 0.28 }, { rx: -0.12, rz: 0.30 }, { rx: -0.12, rz: 0.28 }],
            leftforearm:  [{ rx: -0.55, ry: -0.35 }, { rx: -0.55, ry: -0.35 }, { rx: -0.55, ry: -0.35 }, { rx: -0.55, ry: -0.35 }, { rx: -0.55, ry: -0.35 }],
            leftupleg:    [{ rx: -0.04, rz: 0.04 }, { rx: -0.04, rz: 0.04 }, { rx: -0.04, rz: 0.04 }, { rx: -0.04, rz: 0.04 }, { rx: -0.04, rz: 0.04 }],
            rightupleg:   [{ rx: 0.04, rz: -0.04 }, { rx: 0.04, rz: -0.04 }, { rx: 0.04, rz: -0.04 }, { rx: 0.04, rz: -0.04 }, { rx: 0.04, rz: -0.04 }]
        });

        // 10. EMOTE_HEART: Both arms arched overhead forming a big Heart shape + gentle joyful sway!
        out.EMOTE_HEART = makeClip('EMOTE_HEART', 1.6, [0, 0.4, 0.8, 1.2, 1.6], {
            hips:         [{ rz: -0.05, dy: 0 }, { rz: 0, dy: -0.03 }, { rz: 0.05, dy: 0 }, { rz: 0, dy: -0.03 }, { rz: -0.05, dy: 0 }],
            spine1:       [{ rx: -0.05, rz: -0.06 }, { rx: -0.02, rz: 0 }, { rx: -0.05, rz: 0.06 }, { rx: -0.02, rz: 0 }, { rx: -0.05, rz: -0.06 }],
            head:         [{ rx: 0.05, rz: -0.08 }, { rx: -0.06, rz: 0 }, { rx: 0.05, rz: 0.08 }, { rx: -0.06, rz: 0 }, { rx: 0.05, rz: -0.08 }],
            leftarm:      [{ rx: -0.18, rz: 2.02 }, { rx: -0.15, rz: 2.12 }, { rx: -0.18, rz: 2.02 }, { rx: -0.15, rz: 2.12 }, { rx: -0.18, rz: 2.02 }],
            leftforearm:  [{ rx: -0.25, rz: 1.15 }, { rx: -0.22, rz: 1.25 }, { rx: -0.25, rz: 1.15 }, { rx: -0.22, rz: 1.25 }, { rx: -0.25, rz: 1.15 }],
            rightarm:     [{ rx: -0.18, rz: -2.02 }, { rx: -0.15, rz: -2.12 }, { rx: -0.18, rz: -2.02 }, { rx: -0.15, rz: -2.12 }, { rx: -0.18, rz: -2.02 }],
            rightforearm: [{ rx: -0.25, rz: -1.15 }, { rx: -0.22, rz: -1.25 }, { rx: -0.25, rz: -1.15 }, { rx: -0.22, rz: -1.25 }, { rx: -0.25, rz: -1.15 }],
            leftupleg:    [{ rx: -0.08, rz: 0.06 }, { rx: -0.15, rz: 0.06 }, { rx: -0.08, rz: 0.06 }, { rx: -0.15, rz: 0.06 }, { rx: -0.08, rz: 0.06 }],
            leftleg:      [{ rx: 0.14 }, { rx: 0.28 }, { rx: 0.14 }, { rx: 0.28 }, { rx: 0.14 }],
            rightupleg:   [{ rx: -0.08, rz: -0.06 }, { rx: -0.15, rz: -0.06 }, { rx: -0.08, rz: -0.06 }, { rx: -0.15, rz: -0.06 }, { rx: -0.08, rz: -0.06 }],
            rightleg:     [{ rx: 0.14 }, { rx: 0.28 }, { rx: 0.14 }, { rx: 0.28 }, { rx: 0.14 }]
        });

        // 11. EMOTE_LAUGH: Belly-laughing lean back + chuckling shoulder bounce + clutching stomach!
        out.EMOTE_LAUGH = makeClip('EMOTE_LAUGH', 0.96, [0, 0.24, 0.48, 0.72, 0.96], {
            hips:         [{ rx: -0.06, dy: -0.03 }, { rx: -0.14, dy: -0.07 }, { rx: -0.04, dy: -0.02 }, { rx: -0.15, dy: -0.08 }, { rx: -0.06, dy: -0.03 }],
            spine:        [{ rx: -0.12 }, { rx: -0.26 }, { rx: -0.08 }, { rx: -0.28 }, { rx: -0.12 }],
            spine2:       [{ rx: -0.10, ry: -0.08 }, { rx: -0.22, ry: 0.08 }, { rx: -0.08, ry: -0.08 }, { rx: -0.24, ry: 0.08 }, { rx: -0.10, ry: -0.08 }],
            head:         [{ rx: -0.28 }, { rx: -0.45 }, { rx: -0.22 }, { rx: -0.48 }, { rx: -0.28 }],
            leftarm:      [{ rx: -0.55, ry: -0.35, rz: 0.12 }, { rx: -0.68, ry: -0.42, rz: 0.18 }, { rx: -0.52, ry: -0.32, rz: 0.10 }, { rx: -0.70, ry: -0.44, rz: 0.20 }, { rx: -0.55, ry: -0.35, rz: 0.12 }],
            leftforearm:  [{ rx: -1.10 }, { rx: -1.25 }, { rx: -1.05 }, { rx: -1.28 }, { rx: -1.10 }],
            rightarm:     [{ rx: -0.55, ry: 0.35, rz: -0.12 }, { rx: -0.68, ry: 0.42, rz: -0.18 }, { rx: -0.52, ry: 0.32, rz: -0.10 }, { rx: -0.70, ry: 0.44, rz: -0.20 }, { rx: -0.55, ry: 0.35, rz: -0.12 }],
            rightforearm: [{ rx: -1.10 }, { rx: -1.25 }, { rx: -1.05 }, { rx: -1.28 }, { rx: -1.10 }],
            leftupleg:    [{ rx: -0.18, rz: 0.08 }, { rx: -0.28, rz: 0.10 }, { rx: -0.15, rz: 0.08 }, { rx: -0.30, rz: 0.10 }, { rx: -0.18, rz: 0.08 }],
            leftleg:      [{ rx: 0.32 }, { rx: 0.50 }, { rx: 0.26 }, { rx: 0.54 }, { rx: 0.32 }],
            rightupleg:   [{ rx: -0.18, rz: -0.08 }, { rx: -0.28, rz: -0.10 }, { rx: -0.15, rz: -0.08 }, { rx: -0.30, rz: -0.10 }, { rx: -0.18, rz: -0.08 }],
            rightleg:     [{ rx: 0.32 }, { rx: 0.50 }, { rx: 0.26 }, { rx: 0.54 }, { rx: 0.32 }]
        });

        // 12. EMOTE_DANCE: Full Victory Dance Groove (alternating arm pumps, hip-hop twist, knee bounce!)
        out.EMOTE_DANCE = makeClip('EMOTE_DANCE', 1.28, [0, 0.32, 0.64, 0.96, 1.28], {
            hips:         [{ ry: -0.26, rz: -0.10, dy: -0.02 }, { ry: 0, rz: 0, dy: -0.13 }, { ry: 0.26, rz: 0.10, dy: -0.02 }, { ry: 0, rz: 0, dy: -0.13 }, { ry: -0.26, rz: -0.10, dy: -0.02 }],
            spine1:       [{ ry: 0.22, rz: 0.12 }, { ry: 0, rz: 0 }, { ry: -0.22, rz: -0.12 }, { ry: 0, rz: 0 }, { ry: 0.22, rz: 0.12 }],
            head:         [{ ry: -0.14, rx: 0.08 }, { ry: 0, rx: -0.10 }, { ry: 0.14, rx: 0.08 }, { ry: 0, rx: -0.10 }, { ry: -0.14, rx: 0.08 }],
            leftarm:      [{ rx: -0.35, rz: 1.85 }, { rx: -0.95, rz: 0.65 }, { rx: -0.65, rz: 0.25 }, { rx: -0.95, rz: 0.65 }, { rx: -0.35, rz: 1.85 }],
            leftforearm:  [{ rx: -0.45 }, { rx: -1.15 }, { rx: -0.95 }, { rx: -1.15 }, { rx: -0.45 }],
            rightarm:     [{ rx: -0.65, rz: -0.25 }, { rx: -0.95, rz: -0.65 }, { rx: -0.35, rz: -1.85 }, { rx: -0.95, rz: -0.65 }, { rx: -0.65, rz: -0.25 }],
            rightforearm: [{ rx: -0.95 }, { rx: -1.15 }, { rx: -0.45 }, { rx: -1.15 }, { rx: -0.95 }],
            leftupleg:    [{ rx: -0.42, rz: 0.14 }, { rx: -0.36, rz: 0.08 }, { rx: -0.08, rz: 0.06 }, { rx: -0.36, rz: 0.08 }, { rx: -0.42, rz: 0.14 }],
            leftleg:      [{ rx: 0.72 }, { rx: 0.68 }, { rx: 0.16 }, { rx: 0.68 }, { rx: 0.72 }],
            rightupleg:   [{ rx: -0.08, rz: -0.06 }, { rx: -0.36, rz: -0.08 }, { rx: -0.42, rz: -0.14 }, { rx: -0.36, rz: -0.08 }, { rx: -0.08, rz: -0.06 }],
            rightleg:     [{ rx: 0.16 }, { rx: 0.68 }, { rx: 0.72 }, { rx: 0.68 }, { rx: 0.16 }]
        });

        return out;
    }

    // ── WORLD-SPACE REST-POSE QUATERNION RETARGETING + YAW STABILIZATION ────────
    _getRetargetedClipsForCharacter(characterMesh) {
        const rigRoot = this._findRigRoot(characterMesh);
        const targetRest = this._extractRestSkeleton(rigRoot);
        if (!targetRest || targetRest.bonesByKey.size === 0) return this.clips;

        const hipsTarget = targetRest.bonesByKey.get('hips');
        const modelKey = (rigRoot.userData && rigRoot.userData.modelKey)
            || (characterMesh && characterMesh.userData && characterMesh.userData.modelKey)
            || rigRoot.name
            || 'rig';
        const sig = `${modelKey}_${targetRest.bonesByKey.size}_${hipsTarget ? hipsTarget.name : 'nohips'}_${Math.round(targetRest.hipsHeight * 100)}_v8_1`;
        if (this.retargetCache.has(sig)) return this.retargetCache.get(sig);

        const sourceRest = this.sourceRestData;

        // Automatic A-pose -> T-pose calibration for LeftArm & RightArm (Freya ~53° A-pose vs Mixamo T-pose)
        const armCalib = {
            left: new THREE.Quaternion(),
            right: new THREE.Quaternion()
        };
        if (sourceRest) {
            const buildCalib = (srcDir, tgtDir) => {
                const q = new THREE.Quaternion();
                if (!srcDir || !tgtDir) return q;
                const dot = THREE.MathUtils.clamp(tgtDir.dot(srcDir), -1, 1);
                const angle = Math.acos(dot);
                if (angle > 0.15 && angle < 1.35) {
                    q.setFromUnitVectors(tgtDir, srcDir);
                    const ident = new THREE.Quaternion();
                    ident.slerp(q, 0.94);
                    return ident.normalize();
                }
                return q;
            };
            armCalib.left = buildCalib(sourceRest.armVectors.leftarm, targetRest.armVectors.leftarm);
            armCalib.right = buildCalib(sourceRest.armVectors.rightarm, targetRest.armVectors.rightarm);
        }

        const boneMap = new Map();
        const leftArmChain = new Set(['leftforearm', 'lefthand']);
        const rightArmChain = new Set(['rightforearm', 'righthand']);

        for (const [key, tgt] of targetRest.bonesByKey.entries()) {
            const src = sourceRest ? sourceRest.bonesByKey.get(key) : null;
            let effTgtParentQuat = tgt.parentModelQuat.clone();
            let poseCalib = null;

            if (key === 'leftarm') {
                poseCalib = armCalib.left;
            } else if (key === 'rightarm') {
                poseCalib = armCalib.right;
            } else if (leftArmChain.has(key)) {
                effTgtParentQuat.premultiply(armCalib.left).normalize();
            } else if (rightArmChain.has(key)) {
                effTgtParentQuat.premultiply(armCalib.right).normalize();
            }

            boneMap.set(key, {
                tgtName: tgt.name,
                src,
                tgt,
                srcParentQuat: src ? src.parentModelQuat.clone() : new THREE.Quaternion(),
                invSrcParentQuat: src ? src.parentModelQuat.clone().invert() : new THREE.Quaternion(),
                invSrcLocalQuat: src ? src.localQuat.clone().invert() : new THREE.Quaternion(),
                effTgtParentQuat,
                invEffTgtParentQuat: effTgtParentQuat.clone().invert(),
                poseCalib
            });
        }

        const srcHips = sourceRest ? sourceRest.bonesByKey.get('hips') : null;
        const srcHipsRefHeight = (srcHips && srcHips.localRestLen > 0.25)
            ? srcHips.localRestLen
            : (sourceRest ? Math.max(0.5, sourceRest.hipsHeight) : 1.0);
        const tgtHipsRefHeight = Math.max(0.2, targetRest.hipsHeight);
        const hipVerticalScale = THREE.MathUtils.clamp(tgtHipsRefHeight / srcHipsRefHeight, 0.25, 2.2);

        const mappedClips = {};
        const qSrc = new THREE.Quaternion();
        const qDeltaModel = new THREE.Quaternion();
        const qTgt = new THREE.Quaternion();
        const qPrev = new THREE.Quaternion();
        const qYawFix = new THREE.Quaternion();
        const vSrc = new THREE.Vector3();
        const vModelDelta = new THREE.Vector3();
        const vLocalDelta = new THREE.Vector3();
        const vFwdTest = new THREE.Vector3();
        const yAxis = new THREE.Vector3(0, 1, 0);

        for (const [state, srcClip] of Object.entries(this.clips)) {
            // Synthetic states will be populated cleanly right after this loop
            if (this.syntheticStates.has(state)) continue;

            // Compute gentle Hips yaw correction for upright locomotion clips that have Mixamo -35..-65deg twist
            let hipsYawCorrectionRad = 0;
            if (this.yawNormalizeStates.has(state)) {
                const hipsMap = boneMap.get('hips');
                if (hipsMap && hipsMap.src) {
                    const hipsQTrack = srcClip.tracks.find(
                        (tr) => tr.name.endsWith('.quaternion') && this._normalizeBoneKey(tr.name.slice(0, tr.name.lastIndexOf('.'))) === 'hips'
                    );
                    if (hipsQTrack && hipsQTrack.values.length >= 4) {
                        const samples = Math.min(hipsQTrack.times.length, 12);
                        let sinSum = 0, cosSum = 0;
                        for (let s = 0; s < samples; s++) {
                            const idx = Math.floor((s / samples) * hipsQTrack.times.length);
                            qSrc.set(
                                hipsQTrack.values[idx * 4],
                                hipsQTrack.values[idx * 4 + 1],
                                hipsQTrack.values[idx * 4 + 2],
                                hipsQTrack.values[idx * 4 + 3]
                            ).normalize();
                            qDeltaModel
                                .copy(hipsMap.srcParentQuat)
                                .multiply(qSrc)
                                .multiply(hipsMap.invSrcLocalQuat)
                                .multiply(hipsMap.invSrcParentQuat)
                                .normalize();
                            vFwdTest.set(0, 0, 1).applyQuaternion(qDeltaModel);
                            const yaw = Math.atan2(vFwdTest.x, vFwdTest.z);
                            sinSum += Math.sin(yaw);
                            cosSum += Math.cos(yaw);
                        }
                        const avgYaw = Math.atan2(sinSum, cosSum);
                        // Keep subtle athletic stance (±10deg) on IDLE/AIM/FIRE, straight ahead (0deg) on RUN/SPRINT/WALK
                        const targetYaw = (state === 'IDLE' || state === 'AIM_IDLE' || state === 'FIRE') ? -0.14 : 0.0;
                        hipsYawCorrectionRad = targetYaw - avgYaw;
                    }
                }
            }
            qYawFix.setFromAxisAngle(yAxis, hipsYawCorrectionRad);

            const newTracks = [];

            for (const track of srcClip.tracks) {
                const dotIdx = track.name.lastIndexOf('.');
                if (dotIdx <= 0) continue;
                const rawBoneName = track.name.slice(0, dotIdx);
                const prop = track.name.slice(dotIdx + 1);
                const key = this._normalizeBoneKey(rawBoneName);

                if (prop === 'scale') continue;

                const mapping = boneMap.get(key);
                if (!mapping) continue;

                if (prop === 'position') {
                    if (key !== 'hips' || !mapping.src) continue;

                    const times = track.times;
                    const srcVals = track.values;
                    const count = times.length;
                    const outVals = new Float32Array(count * 3);

                    const srcRestPos = mapping.src.localPos;
                    const tgtRestPos = mapping.tgt.localPos;
                    const srcParentQ = mapping.srcParentQuat;
                    const invTgtParentQ = mapping.tgt.parentModelQuat.clone().invert();
                    const tgtParentScaleY = Math.max(0.001, Math.abs(mapping.tgt.parentModelScale.y));

                    // Synthetic crouch clips handle exact grounded hip height directly
                    const crouchBias = 0;
                    const minDrop = -tgtHipsRefHeight * 0.84;
                    const maxRise = tgtHipsRefHeight * 0.36;

                    for (let i = 0; i < count; i++) {
                        vSrc.set(
                            srcVals[i * 3] - srcRestPos.x,
                            srcVals[i * 3 + 1] - srcRestPos.y,
                            srcVals[i * 3 + 2] - srcRestPos.z
                        );
                        vModelDelta.copy(vSrc).applyQuaternion(srcParentQ);

                        const scaledY = THREE.MathUtils.clamp(vModelDelta.y * hipVerticalScale + crouchBias, minDrop, maxRise);
                        vLocalDelta.set(0, scaledY / tgtParentScaleY, 0).applyQuaternion(invTgtParentQ);

                        outVals[i * 3]     = tgtRestPos.x + vLocalDelta.x;
                        outVals[i * 3 + 1] = tgtRestPos.y + vLocalDelta.y;
                        outVals[i * 3 + 2] = tgtRestPos.z + vLocalDelta.z;
                    }

                    newTracks.push(new THREE.VectorKeyframeTrack(`${mapping.tgtName}.position`, times.slice(), outVals));
                    continue;
                }

                if (prop === 'quaternion') {
                    const times = track.times;
                    const srcVals = track.values;
                    const count = times.length;
                    const outVals = new Float32Array(count * 4);

                    if (!mapping.src) {
                        for (let i = 0; i < srcVals.length; i++) outVals[i] = srcVals[i];
                        newTracks.push(new THREE.QuaternionKeyframeTrack(`${mapping.tgtName}.quaternion`, times.slice(), outVals));
                        continue;
                    }

                    const srcParentQ = mapping.srcParentQuat;
                    const invSrcParentQ = mapping.invSrcParentQuat;
                    const invSrcLocalQ = mapping.invSrcLocalQuat;
                    const effTgtParentQ = mapping.effTgtParentQuat;
                    const invEffTgtParentQ = mapping.invEffTgtParentQuat;
                    const tgtLocalRestQ = mapping.tgt.localQuat;
                    const poseCalib = mapping.poseCalib;
                    const applyYawFix = (key === 'hips' && Math.abs(hipsYawCorrectionRad) > 0.01);

                    for (let i = 0; i < count; i++) {
                        qSrc.set(
                            srcVals[i * 4],
                            srcVals[i * 4 + 1],
                            srcVals[i * 4 + 2],
                            srcVals[i * 4 + 3]
                        ).normalize();

                        qDeltaModel
                            .copy(srcParentQ)
                            .multiply(qSrc)
                            .multiply(invSrcLocalQ)
                            .multiply(invSrcParentQ)
                            .normalize();

                        if (applyYawFix) {
                            qDeltaModel.premultiply(qYawFix).normalize();
                        }

                        qTgt.copy(invEffTgtParentQ).multiply(qDeltaModel);
                        if (poseCalib) qTgt.multiply(poseCalib);
                        qTgt.multiply(effTgtParentQ).multiply(tgtLocalRestQ).normalize();

                        if (i > 0 && qPrev.dot(qTgt) < 0) {
                            qTgt.set(-qTgt.x, -qTgt.y, -qTgt.z, -qTgt.w);
                        }
                        qPrev.copy(qTgt);

                        outVals[i * 4]     = qTgt.x;
                        outVals[i * 4 + 1] = qTgt.y;
                        outVals[i * 4 + 2] = qTgt.z;
                        outVals[i * 4 + 3] = qTgt.w;
                    }

                    newTracks.push(new THREE.QuaternionKeyframeTrack(`${mapping.tgtName}.quaternion`, times.slice(), outVals));
                }
            }

            mappedClips[state] = new THREE.AnimationClip(state, srcClip.duration, newTracks);
        }

        // Merge in precision synthetic clips (PARACHUTE, SKYDIVE, FALL, LAND, CROUCH_IDLE, RELOAD, GRENADE_THROW, HIT)
        const synthClips = this._buildSyntheticClips(boneMap, targetRest);
        Object.assign(mappedClips, synthClips);

        this.retargetCache.set(sig, mappedClips);
        console.log(
            `[AnimSystem] Retargeted ${Object.keys(mappedClips).length} clips for ${sig} (hipScale=${hipVerticalScale.toFixed(3)}).`
        );
        return mappedClips;
    }

    attachToCharacter(characterMesh) {
        if (!characterMesh) return null;
        if (characterMesh.userData && characterMesh.userData.hasSkinnedMesh === false) {
            return null;
        }

        let mixer = this.mixers.get(characterMesh);
        if (!mixer) {
            mixer = new THREE.AnimationMixer(characterMesh);
            this.mixers.set(characterMesh, mixer);
            this.actions.set(characterMesh, {});
            this.currentStates.set(characterMesh, null);
            this.registeredCharacters.add(characterMesh);
        }

        this.rebindCharacter(characterMesh);
        return mixer;
    }

    detachCharacter(characterMesh) {
        if (!characterMesh) return;
        const mixer = this.mixers.get(characterMesh);
        if (mixer) mixer.stopAllAction();
        this.currentStates.delete(characterMesh);
        this.actionLocks.delete(characterMesh);
        this.registeredCharacters.delete(characterMesh);
    }

    rebindCharacter(characterMesh) {
        if (!characterMesh || !this.isReady) return;
        const mixer = this.mixers.get(characterMesh);
        if (!mixer) return;

        mixer.stopAllAction();

        const rigRoot = this._findRigRoot(characterMesh);
        if (rigRoot && rigRoot.userData && rigRoot.userData.restBonePoses) {
            const poses = rigRoot.userData.restBonePoses;
            rigRoot.traverse((n) => {
                if (n.isBone && poses.has(n.name)) {
                    const p = poses.get(n.name);
                    n.position.copy(p.pos);
                    n.quaternion.copy(p.quat);
                    n.scale.copy(p.scale);
                }
            });
            rigRoot.updateMatrixWorld(true);
        }

        const clipSet = this._getRetargetedClipsForCharacter(characterMesh);
        const actionMap = {};
        this.actions.set(characterMesh, actionMap);

        for (const [stateName, clip] of Object.entries(clipSet)) {
            if (!clip || !clip.tracks || clip.tracks.length === 0) continue;
            try {
                const action = mixer.clipAction(clip);
                action.setEffectiveWeight(0);
                actionMap[stateName] = action;
            } catch (e) {
                // Ignore unsupported track bindings gracefully
            }
        }

        this.currentStates.set(characterMesh, null);
        if (actionMap['IDLE']) {
            this.transitionTo(characterMesh, 'IDLE', { blendIn: 0.08, force: true });
            mixer.update(0.001);
        }
    }

    transitionTo(characterMesh, newState, options = {}) {
        if (!characterMesh) return;
        const mixer = this.mixers.get(characterMesh);
        if (!mixer) return;

        const currentState = this.currentStates.get(characterMesh);
        if (currentState === newState && !options.force) return;

        const actionMap = this.actions.get(characterMesh);
        if (!actionMap || !actionMap[newState]) return;

        const stateDef = this.states[newState] || { loop: true, blendIn: 0.16, timeScale: 1.0 };
        const blendDuration = options.blendIn ?? stateDef.blendIn ?? 0.14;
        const newAction = actionMap[newState];

        if (currentState && actionMap[currentState] && actionMap[currentState] !== newAction) {
            actionMap[currentState].fadeOut(blendDuration);
        }

        newAction.enabled = true;
        newAction.loop = stateDef.loop ? THREE.LoopRepeat : THREE.LoopOnce;
        newAction.clampWhenFinished = !stateDef.loop;
        newAction.timeScale = options.timeScale ?? stateDef.timeScale ?? 1.0;

        newAction.reset();
        newAction.setEffectiveWeight(1);
        newAction.fadeIn(blendDuration);
        newAction.play();

        this.currentStates.set(characterMesh, newState);

        if (!stateDef.loop && options.onComplete) {
            const onFinished = (e) => {
                if (e.action === newAction) {
                    mixer.removeEventListener('finished', onFinished);
                    options.onComplete();
                }
            };
            mixer.addEventListener('finished', onFinished);
        }
    }

    // ── EXACT 1:1 MOVEMENT + COMBAT STATE MACHINE ──────────────────────────────
    evaluateState(entity, isFiring, isAiming) {
        if (!entity.isAlive) {
            return (entity.posture === 'PRONE') ? 'DEATH_PRONE' : 'DEATH';
        }
        if (entity.inPlane) return 'IDLE';

        if (entity.isSkydiving && !entity.isParachuteOpen) return 'SKYDIVE';
        if (entity.isParachuteOpen) return 'PARACHUTE';

        const vxRaw = entity.velocity ? entity.velocity.x : 0;
        const vzRaw = entity.velocity ? entity.velocity.z : 0;
        const hSpeed = Math.hypot(vxRaw, vzRaw);
        const isMoving = hSpeed > 0.45;

        if (entity.isSwimming) {
            return isMoving ? 'SWIM' : 'SWIM_IDLE';
        }

        // Respect short one-shot action locks (GRENADE_THROW, RELOAD, LAND, HIT)
        const lock = this.actionLocks.get(entity.blenderModel);
        if (lock && performance.now() < lock.until) {
            if (!entity.isSliding && entity.isGrounded) {
                return lock.state;
            }
        }

        if (entity.isSliding) return 'SLIDE';

        if (entity.isGrounded === false) {
            if (entity.velocity && entity.velocity.y < -2.6) return 'FALL';
            if (entity.velocity && entity.velocity.y > 1.2) return 'JUMP';
        }

        // Determine whether character is actually holding a firearm (vs bare fists / unarmed!)
        const isLocalPlayer = (typeof window !== 'undefined' && window.player === entity);
        let isArmed = true;
        if (typeof entity.isArmed === 'boolean') {
            isArmed = entity.isArmed;
        } else if (isLocalPlayer && typeof window !== 'undefined' && window.inventory) {
            const aw = window.inventory.getActiveWeapon();
            isArmed = !!(aw && !aw.isMelee);
        }

        if (entity.posture === 'PRONE') {
            if (isFiring && isArmed) return 'PRONE_FIRE';
            return isMoving ? 'PRONE_MOVE' : 'PRONE_IDLE';
        }

        if (entity.posture === 'CROUCH') {
            if (!isArmed) {
                return isMoving ? 'UNARMED_CROUCH_WALK' : 'UNARMED_CROUCH_IDLE';
            }
            if (isFiring && !isMoving) return 'CROUCH_IDLE';
            return isMoving ? 'CROUCH_WALK' : 'CROUCH_IDLE';
        }

        // Emotes play cleanly on BOTH local and remote character rigs (micro-drift <= 1.2 m/s won't block emotes!)
        if (entity.activeEmote && !isFiring && hSpeed <= 1.2) {
            const emoteState = this.emoteToAnimationState(entity.activeEmote);
            if (emoteState) return emoteState;
        }

        if (!isMoving) {
            if (isFiring && isArmed) return 'FIRE';
            if (!isArmed && !isAiming) return 'UNARMED_IDLE';
            return isAiming ? 'AIM_IDLE' : 'IDLE';
        }

        if (isFiring && isArmed && hSpeed < 3.6) {
            return 'FIRE';
        }

        // 8-way strafe & backpedal detection ONLY when aiming/firing with a gun
        if (isArmed && (isAiming || isFiring)) {
            const invLen = 1 / Math.max(0.001, hSpeed);
            const vx = vxRaw * invLen;
            const vz = vzRaw * invLen;
            const yaw = entity.rotationY || 0;
            const fwdX = -Math.sin(yaw);
            const fwdZ = -Math.cos(yaw);
            const rightX = Math.cos(yaw);
            const rightZ = -Math.sin(yaw);

            const dotFwd = vx * fwdX + vz * fwdZ;
            const dotRight = vx * rightX + vz * rightZ;

            if (dotFwd < -0.45) return 'WALK_BACK';
            if (dotRight > 0.55) return 'WALK_RIGHT';
            if (dotRight < -0.55) return 'WALK_LEFT';
            return (hSpeed > 5.8) ? 'ARMED_RUN' : 'WALK';
        }

        // Free 360-degree locomotion:
        // Unarmed -> natural pumping arm swing; Armed -> fluid tactical low-ready carry!
        if (!isArmed) {
            if ((entity.isSprinting || entity.autoRun) && hSpeed > 8.0) return 'UNARMED_SPRINT';
            if (hSpeed > 5.0) return 'UNARMED_RUN';
            return 'UNARMED_WALK';
        }

        if ((entity.isSprinting || entity.autoRun) && hSpeed > 8.0) {
            return 'ARMED_SPRINT';
        }
        if (hSpeed > 5.4) return 'ARMED_RUN';
        return 'WALK';
    }

    update(dt, characterMesh, entity, isFiring, isAiming) {
        if (!characterMesh || !this.isReady) return;
        const mixer = this.mixers.get(characterMesh);
        if (!mixer) return;

        const targetState = this.evaluateState(entity, isFiring, isAiming);
        this.transitionTo(characterMesh, targetState);

        const stateDef = this.states[targetState];
        const actionMap = this.actions.get(characterMesh);
        if (stateDef && stateDef.refSpeed && actionMap && actionMap[targetState]) {
            const hSpeed = Math.hypot(entity.velocity ? entity.velocity.x : 0, entity.velocity ? entity.velocity.z : 0);
            const synced = THREE.MathUtils.clamp((hSpeed / stateDef.refSpeed) * stateDef.timeScale, 0.60, 1.65);
            actionMap[targetState].timeScale = synced;
        }

        mixer.update(dt);
    }

    triggerAction(characterMesh, state, onComplete, lockDurationMs = 450) {
        if (!characterMesh || !this.isReady) return;
        if (lockDurationMs > 0) {
            this.actionLocks.set(characterMesh, {
                state: state,
                until: performance.now() + lockDurationMs
            });
        }
        this.transitionTo(characterMesh, state, { onComplete, force: true });
    }

    normalizeEmoteId(input) {
        if (!input) return 'emote_wave';
        const raw = String(input).trim();
        const lower = raw.toLowerCase();
        if (lower === 'emote_wave' || lower === 'wave' || lower === 'hi' || lower === 'hello' || raw === 'EMOTE_WAVE') return 'emote_wave';
        if (lower === 'emote_heart' || lower === 'heart' || lower === 'love' || raw === 'EMOTE_HEART') return 'emote_heart';
        if (lower === 'emote_laugh' || lower === 'laugh' || lower === 'lol' || raw === 'EMOTE_LAUGH') return 'emote_laugh';
        if (lower === 'emote_dance' || lower === 'dance' || lower === 'party' || lower === 'booyah' || raw === 'EMOTE_DANCE') return 'emote_dance';

        // Map raw Unicode emojis (both WarLand wheel + Universal 12-emoji Firestore chat) to exact skeletal emotes
        const emojiToEmote = {
            '👋': 'emote_wave',
            '👏': 'emote_wave',
            '👍': 'emote_wave',
            '😀': 'emote_wave',
            '❤️': 'emote_heart',
            '❤': 'emote_heart',
            '😍': 'emote_heart',
            '💖': 'emote_heart',
            '😂': 'emote_laugh',
            '🤣': 'emote_laugh',
            '😭': 'emote_laugh',
            '😡': 'emote_laugh',
            '🕺': 'emote_dance',
            '💃': 'emote_dance',
            '🎉': 'emote_dance',
            '🔥': 'emote_dance',
            '😎': 'emote_dance',
            '👑': 'emote_dance',
            '💪': 'emote_dance'
        };
        return emojiToEmote[raw] || 'emote_wave';
    }

    emoteToAnimationState(input) {
        const id = this.normalizeEmoteId(input);
        const map = {
            emote_wave: 'EMOTE_WAVE',
            emote_heart: 'EMOTE_HEART',
            emote_laugh: 'EMOTE_LAUGH',
            emote_dance: 'EMOTE_DANCE'
        };
        return map[id] || 'EMOTE_WAVE';
    }

    emoteToFirestoreEmoji(emoteId, rawGlyph = null) {
        // Must match deployed firestore.rules allowed emoji whitelist:
        // ['😀', '😂', '🔥', '👏', '😎', '😡', '😭', '🎉', '👑', '💪', '❤️', '👍']
        const allowed = new Set(['😀', '😂', '🔥', '👏', '😎', '😡', '😭', '🎉', '👑', '💪', '❤️', '👍']);
        if (rawGlyph && allowed.has(String(rawGlyph).trim())) {
            return String(rawGlyph).trim();
        }
        const id = this.normalizeEmoteId(emoteId);
        const map = {
            emote_wave: '👏',
            emote_heart: '❤️',
            emote_laugh: '😂',
            emote_dance: '🎉'
        };
        return map[id] || '👏';
    }

    getState(characterMesh) {
        return this.currentStates.get(characterMesh) || 'IDLE';
    }
}

window.animationSystem = new AnimationSystem();
