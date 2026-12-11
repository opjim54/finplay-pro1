// War Land 3D - Smart Tactical AI NPC Bot Engine (Max 20 Players: 1 Player + 19 Combatants) (v4.3)
// Diverse 3D Character Archetypes, Two-Handed Gun Mount, Realistic Combat & Patrol

const BOT_NAMES = [
    "Ghost_Sniper", "Viper_99", "Delta_Fox", "Shadow_Rider", "Cyber_Rex",
    "Blaze_Killa", "Titan_Alpha", "Frost_Byte", "Raven_X", "Havoc_Storm",
    "Iron_Fist", "Cobra_Strike", "Apex_Predator", "Phantom_Ops", "Rogue_Wave",
    "Bullet_Rain", "Savage_Beast", "Zero_Cool", "Night_Crawler", "Skull_Crusher",
    "Dead_Eye", "War_Machine", "Thunder_Bolt", "Eagle_Eye", "Wolf_Pack"
];

// Roster of Diverse 3D Character Archetypes (Female Operatives Only: Freya, Asian Agent, Agent Sophia)
const BOT_ARCHETYPES = ['war_char_eva', 'asian', 'sophia', 'war_char_commando', 'war_char_neon', 'mercenary', 'war_char_cyborg', 'war_char_crimson', 'medic'];

class BotAi {
    constructor(scene, map, id, name, spawnPos) {
        this.scene = scene;
        this.map = map;
        this.id = id;
        this.name = name;

        this.position = spawnPos.clone();
        this.targetGroundPos = spawnPos.clone();
        this.targetGroundPos.y = 0;
        this.velocity = new THREE.Vector3();
        this.rotationY = Math.random() * Math.PI * 2;
        this.hp = 100;
        this.maxHp = 100;
        this.isAlive = true;

        // Ground Spawn State (Direct Island deployment without airplane drop)
        this.inPlane = false;
        this.planeDropProgress = 0;
        this.isSkydiving = false;
        this.isParachuteOpen = false;
        this.skydiveSpeed = -28.0;
        this.parachuteGlideSpeed = -9.5;
        this.chuteOpenAlt = 40.0;

        this.state = 'PATROL'; // 'PATROL', 'COMBAT', 'COVER'
        this.targetPos = spawnPos.clone();
        this.stateTimer = Math.random() * 4.0;
        this.fireCooldown = 0;
        this.aimReactionTimer = 0;
        this.strafeDir = 1;

        // Recoil, Grounding & Performance Throttling Variables
        this.recoilZ = 0;
        this.recoilPitch = 0;
        this.isGrounded = true;
        this.isDying = false;
        this.deathTimer = 0;
        this.animAccumDt = 0;
        this.animFrameCounter = id % 4;
        this.posture = 'STAND';
        this.avoidTimer = 0;
        this.avoidSign = 1;
        this.stuckTime = 0;

        // Remote / Synced Emote & Online Peer Identity State
        this.activeEmote = null;
        this.activeEmoteGlyph = '';
        this.emoteTimer = 0;
        this.isRemotePeer = false;
        this.remoteUid = null;

        // Reusable scratch vectors (zero per-frame GC churn across bots!)
        this._tmpToTgt = new THREE.Vector3();
        this._tmpMoveDir = new THREE.Vector3();
        this._tmpDir = new THREE.Vector3();
        this._tmpNextPos = new THREE.Vector3();

        // Visual Mesh (initially hidden inside plane)
        this.mesh = new THREE.Group();
        this.mesh.rotation.order = 'YXZ'; // Apply Y yaw first so death/skydive pitch tilts along bot facing
        this.mesh.visible = false;
        this.hitAnimTimer = 0;
        this.buildBotMesh();
        this.mesh.position.copy(this.position);
        this.scene.add(this.mesh);
    }

    buildBotMesh() {
        // 1. Pick a unique character archetype from diverse roster
        const charType = BOT_ARCHETYPES[this.id % BOT_ARCHETYPES.length];
        let bModel = null;
        if (window.blenderAssetLoader) {
            bModel = window.blenderAssetLoader.createCharacterInstance(charType);
            if (bModel) {
                bModel.rotation.y = Math.PI; // Align CC3 model facing -Z forward
                this.blenderModel = bModel;
                this.mesh.add(bModel);

                const findBone = (m, names) => {
                    if (!m) return null;
                    for (const n of names) {
                        const b = m.getObjectByName(n);
                        if (b) return b;
                    }
                    return null;
                };

                this.blenderPelvis = findBone(bModel, ['mixamorig:Hips', 'CC_Base_Pelvis', 'pelvis', 'Hips', 'DEF-spine', 'Char_Pelvis']);
                this.blenderTorso = findBone(bModel, ['mixamorig:Spine1', 'mixamorig:Spine', 'CC_Base_Waist', 'CC_Base_Spine01', 'spine', 'Spine', 'DEF-spine.002', 'Char_Torso']);
                this.blenderHead = findBone(bModel, ['mixamorig:Head', 'CC_Base_Head', 'head', 'Head', 'DEF-spine.006', 'Char_Head']);
                this.blenderArmL = findBone(bModel, ['mixamorig:LeftArm', 'CC_Base_L_Upperarm', 'upper_arm.L', 'DEF-upper_arm.L', 'LeftArm', 'Char_Arm_L']);
                this.blenderArmR = findBone(bModel, ['mixamorig:RightArm', 'CC_Base_R_Upperarm', 'upper_arm.R', 'DEF-upper_arm.R', 'RightArm', 'Char_Arm_R']);
                this.blenderForearmL = findBone(bModel, ['mixamorig:LeftForeArm', 'CC_Base_L_Forearm', 'forearm.L', 'DEF-forearm.L', 'LeftForeArm', 'Char_Forearm_L']);
                this.blenderForearmR = findBone(bModel, ['mixamorig:RightForeArm', 'CC_Base_R_Forearm', 'forearm.R', 'DEF-forearm.R', 'RightForeArm', 'Char_Forearm_R']);
                this.blenderLegL = findBone(bModel, ['mixamorig:LeftUpLeg', 'CC_Base_L_Thigh', 'thigh.L', 'DEF-thigh.L', 'LeftUpLeg', 'Char_Leg_L']);
                this.blenderLegR = findBone(bModel, ['mixamorig:RightUpLeg', 'CC_Base_R_Thigh', 'thigh.R', 'DEF-thigh.R', 'RightUpLeg', 'Char_Leg_R']);
                this.blenderCalfL = findBone(bModel, ['mixamorig:LeftLeg', 'CC_Base_L_Calf', 'calf.L', 'DEF-calf.L', 'LeftLeg', 'Char_Calf_L']);
                this.blenderCalfR = findBone(bModel, ['mixamorig:RightLeg', 'CC_Base_R_Calf', 'calf.R', 'DEF-calf.R', 'RightLeg', 'Char_Calf_R']);
                this.animCycle = Math.random() * Math.PI * 2;

                if (window.animationSystem && bModel.userData && bModel.userData.hasSkinnedMesh) {
                    window.animationSystem.attachToCharacter(bModel);
                }
            }
        }

        // Fallback procedural geometry if 3D model failed
        if (!bModel) {
            const colors = [0x15803D, 0x1E3A8A, 0x374151, 0x7C2D12, 0x4C1D95];
            const shirtColor = colors[this.id % colors.length];
            const skinMat = new THREE.MeshLambertMaterial({ color: 0xFDE047 });
            const shirtMat = new THREE.MeshStandardMaterial({ color: shirtColor, roughness: 0.6 });
            const pantsMat = new THREE.MeshStandardMaterial({ color: 0x1F2937, roughness: 0.7 });

            this.torso = new THREE.Mesh(new THREE.CylinderGeometry(0.24, 0.22, 0.75, 10), shirtMat);
            this.torso.position.y = 1.35;
            this.mesh.add(this.torso);

            this.head = new THREE.Mesh(new THREE.SphereGeometry(0.20, 10, 10), skinMat);
            this.head.position.y = 1.9;
            this.mesh.add(this.head);

            this.leftLeg = new THREE.Mesh(new THREE.CylinderGeometry(0.09, 0.07, 0.85, 8), pantsMat);
            this.leftLeg.position.set(-0.16, 0.45, 0);
            this.mesh.add(this.leftLeg);

            this.rightLeg = new THREE.Mesh(new THREE.CylinderGeometry(0.09, 0.07, 0.85, 8), pantsMat);
            this.rightLeg.position.set(0.16, 0.45, 0);
            this.mesh.add(this.rightLeg);
        }

        // Parachute & Waist Harness Mount
        this.parachuteMount = new THREE.Group();
        this.parachuteMount.position.set(0, 0.95, 0);
        this.parachuteMount.visible = false;
        this.mesh.add(this.parachuteMount);

        if (window.blenderAssetLoader) {
            const pModel = window.blenderAssetLoader.createParachuteInstance();
            if (pModel) {
                this.parachuteMount.add(pModel);
            }
        }

        // 2. Weapon Mount Socket (Anchored to Upper Chest, in front)
        this.weaponMount = new THREE.Group();
        this.weaponMount.position.set(0.12, 1.25, -0.32);
        this.mesh.add(this.weaponMount);

        // Assign weapon by bot specialization
        let weaponKey = 'GUN_AK47';
        this.weaponId = 'AK47';
        if (this.id % 4 === 1) { weaponKey = 'GUN_AWM'; this.weaponId = 'AWM'; }
        else if (this.id % 4 === 2) { weaponKey = 'GUN_SPAS12'; this.weaponId = 'SPAS12'; }
        else if (this.id % 4 === 3) { weaponKey = 'GUN_DEAGLE'; this.weaponId = 'DEAGLE'; }

        if (window.blenderAssetLoader) {
            const gun = window.blenderAssetLoader.createWeaponInstance(weaponKey);
            if (gun) {
                gun.position.set(0, 0, 0);
                gun.rotation.set(Math.PI, Math.PI, Math.PI);
                this.weaponMount.add(gun);
            }
        }

        // Muzzle Flash Point
        this.muzzlePoint = new THREE.Object3D();
        this.muzzlePoint.position.set(0, 0.015, -0.66);
        this.weaponMount.add(this.muzzlePoint);

        const flashMat = new THREE.MeshBasicMaterial({ color: 0xFDE047, transparent: true, opacity: 0 });
        this.flashMesh = new THREE.Mesh(new THREE.OctahedronGeometry(0.10), flashMat);
        this.flashMesh.position.copy(this.muzzlePoint.position);
        this.weaponMount.add(this.flashMesh);

        // 3. Overhead Floating 3D Emote Bubble (visible to all players when this peer emotes!)
        this.emoteBubble = new THREE.Group();
        this.emoteBubble.position.set(0, 2.38, 0);
        this.emoteBubble.visible = false;
        const bCanvas = document.createElement('canvas');
        bCanvas.width = 128;
        bCanvas.height = 128;
        this.bubbleCtx = bCanvas.getContext('2d');
        this.bubbleTexture = new THREE.CanvasTexture(bCanvas);
        const bMat = new THREE.SpriteMaterial({
            map: this.bubbleTexture,
            transparent: true,
            depthTest: false
        });
        this.bubbleSprite = new THREE.Sprite(bMat);
        this.bubbleSprite.scale.set(0.82, 0.82, 1);
        this.emoteBubble.add(this.bubbleSprite);
        this.mesh.add(this.emoteBubble);
    }

    setOnlinePeerIdentity(uid, displayName) {
        this.isRemotePeer = true;
        this.remoteUid = uid || this.remoteUid || ('peer_' + this.id);
        if (displayName) this.name = displayName;

        if (!this.nameTagSprite && window.THREE) {
            const canvas = document.createElement('canvas');
            canvas.width = 256;
            canvas.height = 64;
            const ctx = canvas.getContext('2d');
            this._nameTagCtx = ctx;
            this._nameTagTex = new THREE.CanvasTexture(canvas);
            const mat = new THREE.SpriteMaterial({
                map: this._nameTagTex,
                transparent: true,
                depthTest: false
            });
            this.nameTagSprite = new THREE.Sprite(mat);
            this.nameTagSprite.scale.set(1.65, 0.42, 1);
            this.nameTagSprite.position.set(0, 2.15, 0);
            this.mesh.add(this.nameTagSprite);
        }
        if (this._nameTagCtx && this._nameTagTex) {
            const ctx = this._nameTagCtx;
            ctx.clearRect(0, 0, 256, 64);
            ctx.fillStyle = 'rgba(15, 23, 42, 0.82)';
            ctx.strokeStyle = '#38BDF8';
            ctx.lineWidth = 3;
            ctx.beginPath();
            ctx.rect(8, 12, 240, 40);
            ctx.fill();
            ctx.stroke();
            ctx.fillStyle = '#E0F2FE';
            ctx.font = 'bold 20px sans-serif';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            const label = ('🌐 ' + (this.name || 'Online')).slice(0, 18);
            ctx.fillText(label, 128, 32);
            this._nameTagTex.needsUpdate = true;
        }
    }

    triggerEmote(emoteOrEmoji, customGlyph = null, durationSec = 3.8) {
        if (!this.isAlive) return;
        const animSys = window.animationSystem;
        const canonicalId = (animSys && typeof animSys.normalizeEmoteId === 'function')
            ? animSys.normalizeEmoteId(emoteOrEmoji)
            : (String(emoteOrEmoji || '').startsWith('emote_') ? emoteOrEmoji : 'emote_wave');

        const defaultGlyphs = {
            emote_wave: '👋',
            emote_heart: '❤️',
            emote_laugh: '😂',
            emote_dance: '🕺'
        };
        const rawStr = typeof emoteOrEmoji === 'string' ? emoteOrEmoji.trim() : '';
        const isRawEmoji = rawStr.length > 0 && !rawStr.startsWith('emote_') && !rawStr.startsWith('EMOTE_');
        const glyph = customGlyph || (isRawEmoji ? rawStr : (defaultGlyphs[canonicalId] || '⭐'));

        this.activeEmote = canonicalId;
        this.activeEmoteGlyph = glyph;
        this.emoteTimer = durationSec;
        this.velocity.set(0, 0, 0);

        // Make sure character is visible and grounded if triggered during match
        if (this.inPlane || this.isSkydiving) {
            this.inPlane = false;
            this.isSkydiving = false;
            this.isParachuteOpen = false;
            this.isGrounded = true;
            if (this.parachuteMount) this.parachuteMount.visible = false;
        }
        this.mesh.visible = true;
        if (this.weaponMount) this.weaponMount.visible = false;

        if (this.emoteBubble && this.bubbleCtx && this.bubbleTexture) {
            this.emoteBubble.visible = true;
            const ctx = this.bubbleCtx;
            ctx.clearRect(0, 0, 128, 128);
            ctx.fillStyle = 'rgba(15, 23, 42, 0.90)';
            ctx.beginPath();
            ctx.arc(64, 64, 56, 0, Math.PI * 2);
            ctx.fill();
            ctx.lineWidth = 5;
            ctx.strokeStyle = this.isRemotePeer ? '#38BDF8' : '#F59E0B';
            ctx.stroke();

            ctx.font = '64px sans-serif';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText(glyph, 64, 64);
            this.bubbleTexture.needsUpdate = true;
        }

        // Play matching skeletal EMOTE_* clip immediately on this remote character's rig!
        if (
            this.blenderModel &&
            this.blenderModel.userData &&
            this.blenderModel.userData.hasSkinnedMesh &&
            animSys &&
            animSys.isReady
        ) {
            const stateKey = typeof animSys.emoteToAnimationState === 'function'
                ? animSys.emoteToAnimationState(canonicalId)
                : 'EMOTE_WAVE';
            if (stateKey) {
                animSys.transitionTo(this.blenderModel, stateKey, { force: true, blendIn: 0.12 });
            }
        }
    }

    hearGunshot(shotPos) {
        if (!this.isAlive) return;
        const dist = this.position.distanceTo(shotPos);
        if (dist < 65) {
            const dir = new THREE.Vector3().subVectors(shotPos, this.position).normalize();
            this.rotationY = Math.atan2(dir.x, dir.z) + Math.PI;
            this.state = 'COMBAT';
            this.targetPos.copy(shotPos);
        }
    }

    takeDamage(amount, attackerName = "Player", weaponId = null) {
        if (!this.isAlive) return;
        this.hp -= amount;

        this.state = 'COMBAT';
        this.stateTimer = 5.0;

        if (this.hp <= 0) {
            this.eliminate(attackerName, weaponId);
        } else {
            this.hitAnimTimer = 0.22;
            if (
                this.blenderModel &&
                this.blenderModel.userData &&
                this.blenderModel.userData.hasSkinnedMesh &&
                window.animationSystem &&
                window.animationSystem.isReady
            ) {
                window.animationSystem.triggerAction(this.blenderModel, 'HIT', null, 180);
            }
        }
    }

    eliminate(attackerName, weaponId = null) {
        if (!this.isAlive) return;
        this.isAlive = false;
        this.isDying = true;
        this.deathTimer = 1.45;
        this.velocity.set(0, 0, 0);

        // Play Death Animation cleanly before removing corpse & spawning Death Box
        const hasRig = !!(
            this.blenderModel &&
            this.blenderModel.userData &&
            this.blenderModel.userData.hasSkinnedMesh &&
            window.animationSystem &&
            window.animationSystem.isReady
        );
        if (hasRig) {
            window.animationSystem.triggerAction(this.blenderModel, 'DEATH', null, 1800);
        }

        if (window.hud) {
            window.hud.addKillFeedEntry(attackerName, this.name, weaponId || 'AK47');
            window.hud.updateAliveCount();
        }

        const isPlayer = (attackerName === "Player" || attackerName === "You" || attackerName === "Warrior_Pro" || attackerName === window.playerIgn);
        if (isPlayer && window.player) {
            window.player.kills++;
            if (window.hud && window.hud.killText) window.hud.killText.textContent = window.player.kills;
            if (window.soundEngine) window.soundEngine.playKillSound();
        }
    }

    update(dt, player) {
        // Play Death Animation cleanly before removing mesh & dropping Death Box
        if (!this.isAlive) {
            if (this.isDying) {
                this.deathTimer -= dt;
                const hasRig = !!(
                    this.blenderModel &&
                    this.blenderModel.userData &&
                    this.blenderModel.userData.hasSkinnedMesh &&
                    window.animationSystem &&
                    window.animationSystem.isReady
                );
                if (hasRig) {
                    window.animationSystem.update(dt, this.blenderModel, this, false, false);
                } else {
                    // Fall backward smoothly for static models
                    this.mesh.rotation.x = THREE.MathUtils.lerp(this.mesh.rotation.x, -Math.PI / 2, dt * 6);
                }
                if (this.deathTimer <= 0) {
                    this.isDying = false;
                    if (window.animationSystem && this.blenderModel) {
                        window.animationSystem.detachCharacter(this.blenderModel);
                    }
                    this.scene.remove(this.mesh);
                    if (window.gameEngine && window.gameEngine.lootManager) {
                        window.gameEngine.lootManager.spawnDeathBox(this.position);
                    }
                }
            }
            return;
        }

        // Waiting inside Airdrop Airplane
        if (this.inPlane) return;

        const distToPlayer = player ? this.position.distanceTo(player.position) : 0;
        const hasRig = !!(
            this.blenderModel &&
            this.blenderModel.userData &&
            this.blenderModel.userData.hasSkinnedMesh &&
            window.animationSystem &&
            window.animationSystem.isReady
        );

        // Distance visibility culling for high FPS on large 520m map (tighter on phones, matches fog)
        const cullDist = (window.gameEngine && window.gameEngine.isMobileWebView) ? 175 : 245;
        this.mesh.visible = distToPlayer < cullDist || this.isSkydiving;
        // Off-screen bots: skeletal animation runs at a much lower rate (skinning is the #1 CPU cost)
        let onScreen = true;
        if (this.mesh.visible && window.__warlandFrustum) {
            if (!this._animSphere) this._animSphere = new THREE.Sphere(new THREE.Vector3(), 1.6);
            this._animSphere.center.set(this.position.x, this.position.y + 0.9, this.position.z);
            onScreen = window.__warlandFrustum.intersectsSphere(this._animSphere);
        }

        // ── SKYDIVING & PARACHUTE DESCENT ────────────────────────────────────
        if (this.isSkydiving) {
            if (this.position.y <= this.chuteOpenAlt && !this.isParachuteOpen) {
                this.isParachuteOpen = true;
                this.parachuteMount.visible = true;
            }

            const vy = this.isParachuteOpen ? this.parachuteGlideSpeed : this.skydiveSpeed;
            const prevSkyY = this.position.y;
            this.position.y += vy * dt;

            // Drift toward ground target
            const toTgt = this._tmpToTgt.subVectors(this.targetPos, this.position);
            toTgt.y = 0;
            if (toTgt.lengthSq() > 1.0) {
                toTgt.normalize();
                const driftSpd = this.isParachuteOpen ? 4.5 : 8.0;
                this.position.x += toTgt.x * driftSpd * dt;
                this.position.z += toTgt.z * driftSpd * dt;
                this.rotationY = Math.atan2(toTgt.x, toTgt.z) + Math.PI;
            }

            const groundUnder = this.map.probeGround(this.position.x, this.position.z, prevSkyY, 0.2);
            const colResult = { groundY: groundUnder };
            if (this.position.y <= colResult.groundY + 0.1) {
                this.position.y = colResult.groundY;
                this.isSkydiving = false;
                this.isParachuteOpen = false;
                this.isGrounded = true;
                this.parachuteMount.visible = false;
            }

            this.mesh.position.copy(this.position);
            this.mesh.rotation.y = this.rotationY;

            if (hasRig && this.mesh.visible) {
                window.animationSystem.update(dt, this.blenderModel, this, false, false);
            } else if (this.mesh.visible) {
                this.animateBotLimbs(dt, false, false);
            }
            return;
        }

        // Active synchronized emote playback on this character (pauses patrol so emote is clearly visible!)
        if (this.activeEmote) {
            this.emoteTimer -= dt;
            if (this.emoteBubble) {
                this.emoteBubble.position.y = 2.42 + Math.sin(performance.now() * 0.008) * 0.08;
            }
            if (this.weaponMount) this.weaponMount.visible = false;
            this.velocity.x = 0;
            this.velocity.z = 0;

            if (this.emoteTimer <= 0) {
                this.activeEmote = null;
                if (this.emoteBubble) this.emoteBubble.visible = false;
                if (this.weaponMount) this.weaponMount.visible = true;
            } else {
                if (hasRig && this.mesh.visible) {
                    window.animationSystem.update(dt, this.blenderModel, this, false, false);
                } else if (this.mesh.visible) {
                    this.animateBotLimbs(dt, false, false);
                }
                return;
            }
        } else if (this.weaponMount && !this.isSkydiving) {
            this.weaponMount.visible = true;
        }

        // Distance-throttled animation update for massive CPU/GPU savings
        if (hasRig && this.mesh.visible) {
            this.animAccumDt += dt;
            this.animFrameCounter++;
            const stride = !onScreen ? 10 : (distToPlayer < 50 ? 1 : (distToPlayer < 110 ? 2 : 4));
            if (this.animFrameCounter % stride === 0) {
                window.animationSystem.update(this.animAccumDt, this.blenderModel, this, this.fireCooldown > 0.75, this.state === 'COMBAT');
                this.animAccumDt = 0;
            }
        }

        // Smooth recoil recovery
        this.recoilZ = THREE.MathUtils.lerp(this.recoilZ, 0, dt * 14);
        this.recoilPitch = THREE.MathUtils.lerp(this.recoilPitch, 0, dt * 16);

        this.stateTimer -= dt;
        this.fireCooldown -= dt;

        // ── COMBAT TARGET SELECTION (Player OR Rival Bots!) ──────────────────
        let bestTarget = null;
        let bestDist = 45.0;

        // Check Player
        if (player && player.isAlive && !player.inPlane && !player.isSkydiving) {
            const d = this.position.distanceTo(player.position);
            if (d < bestDist) {
                bestDist = d;
                bestTarget = { isPlayer: true, entity: player, position: player.position };
            }
        }

        // Check Rival Bots for bot-vs-bot firefights!
        if (window.gameEngine && window.gameEngine.botManager) {
            for (const other of window.gameEngine.botManager.bots) {
                if (other === this || !other.isAlive || other.inPlane || other.isSkydiving) continue;
                const d = this.position.distanceTo(other.position);
                if (d < bestDist) {
                    bestDist = d;
                    bestTarget = { isPlayer: false, entity: other, position: other.position };
                }
            }
        }

        // Line-of-sight gate (throttled): never "see" or shoot targets through walls
        if (bestTarget && this.map && typeof this.map.hasLineOfSight === 'function') {
            this.losTimer = (this.losTimer || 0) - dt;
            if (this.losTimer <= 0 || this._losTarget !== bestTarget.entity) {
                this.losTimer = 0.3 + Math.random() * 0.25;
                this._losTarget = bestTarget.entity;
                const eye = this._losEye || (this._losEye = new THREE.Vector3());
                const tgt = this._losTgt || (this._losTgt = new THREE.Vector3());
                eye.set(this.position.x, this.position.y + 1.55, this.position.z);
                tgt.set(bestTarget.position.x, bestTarget.position.y + 1.3, bestTarget.position.z);
                this._losOk = this.map.hasLineOfSight(eye, tgt);
            }
            if (!this._losOk) {
                // Hunt toward the last known position instead of shooting through walls
                if (this.state === 'COMBAT') {
                    this.state = 'PATROL';
                    this.stateTimer = 2.0;
                }
                this.targetPos.set(bestTarget.position.x, 0, bestTarget.position.z);
                bestTarget = null;
            }
        }

        const sz = window.safeZoneState;
        const distToCurrentZone = sz && sz.active
            ? Math.hypot(this.position.x - sz.currentX, this.position.z - sz.currentZ)
            : 0;
        const distToNextZone = sz && sz.active
            ? Math.hypot(this.position.x - sz.nextX, this.position.z - sz.nextZ)
            : 0;
        const outsideCurrentZone = !!(sz && sz.active && distToCurrentZone > Math.max(4, sz.currentRadius - 4));
        const outsideNextZone = !!(sz && sz.active && distToNextZone > Math.max(4, sz.nextRadius * 0.88));
        const urgentZonePush = outsideCurrentZone || (sz && sz.active && sz.state === 'SHRINKING' && outsideNextZone);

        if (bestTarget && (!outsideCurrentZone || bestDist < 26.0)) {
            if (this.state !== 'COMBAT') {
                this.state = 'COMBAT';
                this.aimReactionTimer = 1.2 + Math.random() * 0.8; // Human-like reaction delay
            }
            this.aimReactionTimer = Math.max(0, this.aimReactionTimer - dt);
        } else if (urgentZonePush) {
            this.state = 'ZONE_RUN';
            const innerSpread = Math.max(2, Math.min(sz.nextRadius * 0.55, 22));
            const angle = (this.id * 1.37) % (Math.PI * 2);
            this.targetPos.set(
                sz.nextX + Math.cos(angle) * innerSpread,
                0,
                sz.nextZ + Math.sin(angle) * innerSpread
            );
        } else if (this.stateTimer <= 0) {
            this.state = (Math.random() < 0.65) ? 'PATROL' : 'COVER';
            this.stateTimer = 3.5 + Math.random() * 4.5;
            const angle = Math.random() * Math.PI * 2;
            if (sz && sz.active) {
                const maxSafeR = Math.max(5, Math.min(sz.nextRadius * 0.82, sz.currentRadius * 0.85));
                const radius = Math.random() * maxSafeR;
                this.targetPos.set(
                    sz.nextX + Math.cos(angle) * radius,
                    0,
                    sz.nextZ + Math.sin(angle) * radius
                );
            } else {
                const radius = 35 + Math.random() * 340;
                this.targetPos.set(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
            }
        }

        const moveDir = this._tmpMoveDir.set(0, 0, 0);
        let speed = urgentZonePush ? 5.9 : 4.3;

        if (this.state === 'COMBAT' && bestTarget) {
            const dirToTarget = this._tmpDir.subVectors(bestTarget.position, this.position);
            dirToTarget.y = 0;
            const dist = dirToTarget.length();
            if (dist > 0.0001) dirToTarget.multiplyScalar(1 / dist);

            // Face target
            this.rotationY = Math.atan2(dirToTarget.x, dirToTarget.z) + Math.PI;

            // Tactical strafe & maintain spacing (pull inward if near storm border)
            if (outsideCurrentZone && sz) {
                moveDir.set(sz.nextX - this.position.x, 0, sz.nextZ - this.position.z).normalize();
            } else if (dist > 24) {
                moveDir.copy(dirToTarget);
            } else if (dist < 9) {
                moveDir.copy(dirToTarget).negate();
            } else {
                moveDir.set(-dirToTarget.z * this.strafeDir, 0, dirToTarget.x * this.strafeDir);
                if (Math.random() < 0.02) this.strafeDir *= -1;
            }

            // Fire burst at target after reaction delay
            if (this.aimReactionTimer <= 0 && this.fireCooldown <= 0 && dist < 45) {
                this.fireAtTarget(bestTarget);
                this.fireCooldown = 0.95 + Math.random() * 0.65;
            }
        } else {
            // Patrol or sprint inward toward Safe Zone
            const toTarget = this._tmpDir.subVectors(this.targetPos, this.position);
            toTarget.y = 0;
            if (toTarget.lengthSq() > 2.25) {
                moveDir.copy(toTarget.normalize());
                this.rotationY = Math.atan2(moveDir.x, moveDir.z) + Math.PI;
            }
            // Opportunistic firing while sprinting into the safe zone
            if (bestTarget && this.fireCooldown <= 0 && bestDist < 34) {
                this.fireAtTarget(bestTarget);
                this.fireCooldown = 1.15 + Math.random() * 0.6;
            }
        }

        // Obstacle avoidance: when blocked by a wall, steer around it for a short while
        if (this.avoidTimer > 0 && moveDir.lengthSq() > 0.01) {
            this.avoidTimer -= dt;
            const ang = this.avoidSign * 1.25;
            const c = Math.cos(ang), sN = Math.sin(ang);
            const ax = moveDir.x * c - moveDir.z * sN;
            const az = moveDir.x * sN + moveDir.z * c;
            moveDir.set(ax, 0, az);
            if (this.state !== 'COMBAT') this.rotationY = Math.atan2(moveDir.x, moveDir.z) + Math.PI;
        }

        // Movement velocity
        this.velocity.x = moveDir.x * speed;
        this.velocity.z = moveDir.z * speed;
        this.velocity.y -= 25.0 * dt;
        if (this.velocity.y < -55) this.velocity.y = -55;

        const nextPos = this._tmpNextPos.set(
            this.position.x + this.velocity.x * dt,
            this.position.y + this.velocity.y * dt,
            this.position.z + this.velocity.z * dt
        );

        const prevX = this.position.x, prevZ = this.position.z;
        if (!this._tmpResolved) this._tmpResolved = new THREE.Vector3();
        const colResult = this.map.resolveCollision(this.position, nextPos, 0.4, 1.8, { out: this._tmpResolved });
        this.position.copy(colResult.position);

        const gY = colResult.groundY;
        if (this.position.y <= gY) {
            this.position.y = gY;
            this.velocity.y = 0;
            this.isGrounded = true;
        } else if (this.isGrounded && this.velocity.y <= 0 && this.position.y - gY < 0.6) {
            this.position.y = gY;
            this.velocity.y = 0;
        } else {
            this.isGrounded = false;
        }

        // Stuck detection -> trigger avoidance steering
        const wanted = speed * dt;
        const movedDist = Math.hypot(this.position.x - prevX, this.position.z - prevZ);
        if (moveDir.lengthSq() > 0.01 && movedDist < wanted * 0.4) {
            this.stuckTime = (this.stuckTime || 0) + dt;
            if (this.stuckTime > 0.3) {
                this.stuckTime = 0;
                this.avoidTimer = 0.7 + Math.random() * 0.8;
                this.avoidSign = Math.random() < 0.5 ? -1 : 1;
                if (this.state !== 'COMBAT') this.stateTimer = Math.min(this.stateTimer, 2.5);
            }
        } else if (this.stuckTime) {
            this.stuckTime = Math.max(0, this.stuckTime - dt * 2);
        }

        this.mesh.position.copy(this.position);
        // Smooth yaw (no snapping when strafing / retargeting)
        let yawDiff = this.rotationY - this.mesh.rotation.y;
        yawDiff = Math.atan2(Math.sin(yawDiff), Math.cos(yawDiff));
        this.mesh.rotation.y += yawDiff * Math.min(1, dt * 10);

        // Fallback procedural limb animation ONLY for non-skinned rigs (skinned rigs updated above)
        const isMoving = moveDir.length() > 0.1;
        if (!hasRig) {
            this.animateBotLimbs(dt, isMoving, this.state === 'COMBAT');
        }

        if (this.weaponMount) {
            this.weaponMount.position.z = -0.32 + this.recoilZ;
            this.weaponMount.rotation.set(-this.recoilPitch, 0, 0);
        }
    }

    _lerpBotBone(bone, rx, ry, rz, t) {
        if (!bone) return;
        const k = Math.min(1.0, t);
        bone.rotation.x = THREE.MathUtils.lerp(bone.rotation.x, rx, k);
        bone.rotation.y = THREE.MathUtils.lerp(bone.rotation.y, ry, k);
        bone.rotation.z = THREE.MathUtils.lerp(bone.rotation.z, rz, k);
    }

    animateBotLimbs(dt, isMoving, inCombat) {
        const safeDt = Math.min(dt || 0.016, 0.05);
        const blend = safeDt * 12.0;
        if (this.animCycle === undefined) this.animCycle = this.id * 1.1;
        if (isMoving) {
            this.animCycle += safeDt * (inCombat ? 9.5 : 8.2);
        }
        const s = Math.sin(this.animCycle);
        const c = Math.cos(this.animCycle);
        const restY = (this.blenderPelvis && this.blenderPelvis.userData && this.blenderPelvis.userData.restY)
            ? this.blenderPelvis.userData.restY
            : 0.86;

        if (this.blenderLegL && this.blenderLegR) {
            if (this.isSkydiving) {
                const flutter = Math.sin(performance.now() * 0.011 + this.id) * 0.14;
                if (this.blenderPelvis) {
                    this.blenderPelvis.position.y = THREE.MathUtils.lerp(this.blenderPelvis.position.y, restY, blend);
                }
                if (this.isParachuteOpen) {
                    this._lerpBotBone(this.blenderPelvis, 0.08, 0, 0, blend);
                    this._lerpBotBone(this.blenderTorso, 0.06, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmL, -2.55, 0, 0.42, blend);
                    this._lerpBotBone(this.blenderForearmL, -0.35, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmR, -2.55, 0, -0.42, blend);
                    this._lerpBotBone(this.blenderForearmR, -0.35, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegL, -0.22 + flutter * 0.3, 0, 0.08, blend);
                    this._lerpBotBone(this.blenderCalfL, 0.48, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegR, 0.14 - flutter * 0.3, 0, -0.08, blend);
                    this._lerpBotBone(this.blenderCalfR, 0.38, 0, 0, blend);
                } else {
                    this._lerpBotBone(this.blenderPelvis, 0.95, 0, 0, blend);
                    this._lerpBotBone(this.blenderTorso, -0.20, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmL, -0.55 + flutter, 0, 1.05, blend);
                    this._lerpBotBone(this.blenderForearmL, -0.50, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmR, -0.55 - flutter, 0, -1.05, blend);
                    this._lerpBotBone(this.blenderForearmR, -0.50, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegL, 0.25 + flutter * 0.4, 0, 0.18, blend);
                    this._lerpBotBone(this.blenderCalfL, 0.60, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegR, 0.25 - flutter * 0.4, 0, -0.18, blend);
                    this._lerpBotBone(this.blenderCalfR, 0.60, 0, 0, blend);
                }
                return;
            }
            if (this.activeEmote) {
                const t = performance.now() * 0.001;
                if (this.blenderPelvis) {
                    this.blenderPelvis.position.y = THREE.MathUtils.lerp(this.blenderPelvis.position.y, restY, blend);
                }
                if (this.activeEmote === 'emote_wave') {
                    this._lerpBotBone(this.blenderTorso, 0, -0.12, 0, blend);
                    this._lerpBotBone(this.blenderHead, -0.05, 0, 0.14, blend);
                    this._lerpBotBone(this.blenderArmR, -2.55, 0, -0.35 + Math.sin(t * 11.0) * 0.35, blend);
                    this._lerpBotBone(this.blenderForearmR, -0.55 + Math.sin(t * 11.0) * 0.35, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmL, -0.08, 0, 0.08, blend);
                    this._lerpBotBone(this.blenderForearmL, -0.22, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegL, 0, 0, 0.04, blend);
                    this._lerpBotBone(this.blenderCalfL, 0.05, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegR, 0, 0, -0.04, blend);
                    this._lerpBotBone(this.blenderCalfR, 0.05, 0, 0, blend);
                } else if (this.activeEmote === 'emote_heart') {
                    const sway = Math.sin(t * 4.5) * 0.10;
                    this._lerpBotBone(this.blenderTorso, -0.05, 0, sway, blend);
                    this._lerpBotBone(this.blenderHead, -0.06, 0, -sway, blend);
                    this._lerpBotBone(this.blenderArmL, -2.55, 0, 0.42, blend);
                    this._lerpBotBone(this.blenderForearmL, -1.25, 0, -0.45, blend);
                    this._lerpBotBone(this.blenderArmR, -2.55, 0, -0.42, blend);
                    this._lerpBotBone(this.blenderForearmR, -1.25, 0, 0.45, blend);
                    this._lerpBotBone(this.blenderLegL, -0.06, 0, 0.06, blend);
                    this._lerpBotBone(this.blenderCalfL, 0.12, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegR, -0.06, 0, -0.06, blend);
                    this._lerpBotBone(this.blenderCalfR, 0.12, 0, 0, blend);
                } else if (this.activeEmote === 'emote_laugh') {
                    const chuckle = Math.sin(t * 14.0);
                    if (this.blenderPelvis) {
                        this.blenderPelvis.position.y = THREE.MathUtils.lerp(this.blenderPelvis.position.y, restY - 0.05 - Math.abs(chuckle) * 0.04, blend);
                    }
                    this._lerpBotBone(this.blenderTorso, -0.26 + chuckle * 0.08, chuckle * 0.08, 0, blend);
                    this._lerpBotBone(this.blenderHead, -0.42 + chuckle * 0.10, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmL, -0.65, 0.35, 0.12, blend);
                    this._lerpBotBone(this.blenderForearmL, -1.25, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmR, -0.65, -0.35, -0.12, blend);
                    this._lerpBotBone(this.blenderForearmR, -1.25, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegL, -0.22, 0, 0.08, blend);
                    this._lerpBotBone(this.blenderCalfL, 0.42, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegR, -0.22, 0, -0.08, blend);
                    this._lerpBotBone(this.blenderCalfR, 0.42, 0, 0, blend);
                } else {
                    const groove = Math.sin(t * 8.5);
                    const bounce = Math.abs(Math.sin(t * 8.5)) * 0.08;
                    if (this.blenderPelvis) {
                        this.blenderPelvis.position.y = THREE.MathUtils.lerp(this.blenderPelvis.position.y, restY - bounce, blend);
                    }
                    this._lerpBotBone(this.blenderTorso, 0.06, groove * 0.28, groove * 0.12, blend);
                    this._lerpBotBone(this.blenderArmL, -1.1 + groove * 0.6, 0, 0.35, blend);
                    this._lerpBotBone(this.blenderForearmL, -1.1, 0, 0, blend);
                    this._lerpBotBone(this.blenderArmR, -1.1 - groove * 0.6, 0, -0.35, blend);
                    this._lerpBotBone(this.blenderForearmR, -1.1, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegL, groove * 0.32, 0, 0.08, blend);
                    this._lerpBotBone(this.blenderCalfL, Math.max(0, -groove * 0.5) + 0.15, 0, 0, blend);
                    this._lerpBotBone(this.blenderLegR, -groove * 0.32, 0, -0.08, blend);
                    this._lerpBotBone(this.blenderCalfR, Math.max(0, groove * 0.5) + 0.15, 0, 0, blend);
                }
                return;
            }
            if (this.hitAnimTimer > 0) {
                this.hitAnimTimer = Math.max(0, this.hitAnimTimer - safeDt);
            }
            if (isMoving) {
                const stride = inCombat ? 0.58 : 0.68;
                const kneeAmp = inCombat ? 0.82 : 0.95;
                if (this.blenderPelvis) {
                    this.blenderPelvis.position.y = THREE.MathUtils.lerp(this.blenderPelvis.position.y, restY + Math.abs(s) * 0.045, blend);
                }
                this._lerpBotBone(this.blenderPelvis, 0, s * 0.08, 0, blend);
                this._lerpBotBone(this.blenderTorso, inCombat ? 0.10 : 0.16, -s * 0.12, 0, blend);
                this._lerpBotBone(this.blenderLegL, s * stride, 0, 0.03, blend);
                this._lerpBotBone(this.blenderCalfL, Math.max(0, c) * kneeAmp + 0.10, 0, 0, blend);
                this._lerpBotBone(this.blenderLegR, -s * stride, 0, -0.03, blend);
                this._lerpBotBone(this.blenderCalfR, Math.max(0, -c) * kneeAmp + 0.10, 0, 0, blend);
            } else {
                if (this.blenderPelvis) {
                    this.blenderPelvis.position.y = THREE.MathUtils.lerp(this.blenderPelvis.position.y, restY, blend);
                }
                this._lerpBotBone(this.blenderPelvis, 0, 0, 0, blend);
                this._lerpBotBone(this.blenderTorso, 0.04, 0, 0, blend);
                this._lerpBotBone(this.blenderLegL, -0.04, 0, 0.05, blend);
                this._lerpBotBone(this.blenderCalfL, 0.08, 0, 0, blend);
                this._lerpBotBone(this.blenderLegR, 0.04, 0, -0.05, blend);
                this._lerpBotBone(this.blenderCalfR, 0.08, 0, 0, blend);
            }

            // Two-handed rifle combat grip with recoil & movement bob
            const bob = isMoving ? s * 0.08 : 0;
            const recoil = this.recoilPitch * 1.4;
            this._lerpBotBone(this.blenderArmR, -1.05 + recoil + bob, 0.12, -0.10, blend);
            this._lerpBotBone(this.blenderForearmR, -0.62, 0.10, 0, blend);
            this._lerpBotBone(this.blenderArmL, -0.98 + recoil - bob * 0.5, -0.34, 0.12, blend);
            this._lerpBotBone(this.blenderForearmL, -0.86, -0.20, 0, blend);
        }

        // Legacy fallback legs
        if (this.leftLeg && this.rightLeg) {
            const legAngle = isMoving ? s * 0.65 : 0;
            this.leftLeg.rotation.x = legAngle;
            this.rightLeg.rotation.x = -legAngle;
        }
    }

    fireAtTarget(target) {
        // Recoil kick
        this.recoilZ = 0.06;
        this.recoilPitch = 0.10;

        // Muzzle flash
        if (this.flashMesh) {
            this.flashMesh.material.opacity = 0.9;
            setTimeout(() => {
                if (this.flashMesh) this.flashMesh.material.opacity = 0;
            }, 50);
        }

        // Sound
        if (window.soundEngine && window.player) {
            const dist = this.position.distanceTo(window.player.position);
            if (dist < 50) window.soundEngine.playShoot('AK47');
        }

        // Bullet tracer line from muzzle to target
        const startPoint = new THREE.Vector3();
        this.muzzlePoint.getWorldPosition(startPoint);

        const targetPoint = target.position.clone().add(new THREE.Vector3(
            (Math.random() - 0.5) * 0.5,
            1.2 + (Math.random() - 0.5) * 0.35,
            (Math.random() - 0.5) * 0.5
        ));

        // Line of sight obstacle check: cannot shoot through walls or Gloo Walls!
        const rayDir = new THREE.Vector3().subVectors(targetPoint, startPoint).normalize();
        const distToTgt = startPoint.distanceTo(targetPoint);
        let blocked = false;

        const map = window.gameEngine && window.gameEngine.map;
        if (map && typeof map.raycast === 'function') {
            const hit = map.raycast(startPoint, rayDir, distToTgt);
            if (hit && hit.dist < distToTgt - 0.3) {
                blocked = true;
                const col = hit.collider;
                if (col && col.gloo && !col.gloo.isDestroyed) col.gloo.takeDamage(12);
                window.gameEngine.spawnBulletTracer(startPoint, hit.point, 0xF59E0B);
            }
        }

        if (!blocked) {
            // Human-like hit accuracy vs spread miss
            const tv = target.entity && target.entity.velocity ? Math.hypot(target.entity.velocity.x, target.entity.velocity.z) : 0;
            const distFactor = Math.max(0.35, 1.0 - distToTgt / 60);
            const moveFactor = tv > 6 ? 0.6 : (tv > 1 ? 0.8 : 1.0);
            const crouchFactor = (target.entity && target.entity.posture === 'CROUCH') ? 0.8 : ((target.entity && target.entity.posture === 'PRONE') ? 0.6 : 1.0);
            const hitChance = (target.isPlayer ? 0.42 : 0.5) * distFactor * moveFactor * crouchFactor;
            const isHit = Math.random() < hitChance;

            if (isHit) {
                if (window.gameEngine) {
                    window.gameEngine.spawnBulletTracer(startPoint, targetPoint, 0xFDE047);
                }

                if (target.isPlayer) {
                    // Balanced, non-lethal damage (3 to 6 damage per hit)
                    target.entity.takeDamage(3.0 + Math.random() * 3.0);
                } else {
                    // Damage against rival bot
                    target.entity.takeDamage(15.0 + Math.random() * 8.0, this.name, this.weaponId || 'AK47');
                }
            } else {
                // Near miss tracer flying past target!
                const missPoint = targetPoint.clone().add(new THREE.Vector3(
                    (Math.random() - 0.5) * 4.2,
                    (Math.random() - 0.5) * 2.8,
                    (Math.random() - 0.5) * 4.2
                ));
                if (window.gameEngine) {
                    window.gameEngine.spawnBulletTracer(startPoint, missPoint, 0xF59E0B);
                }
            }
        }
    }
}

class BotManager {
    constructor(scene, map) {
        this.scene = scene;
        this.map = map;
        this.bots = [];
    }

    spawnBots(count = 19) {
        // Distributed across all districts of the expanded 520m WarLand island
        const spawns = [
            new THREE.Vector3(-45, 0, -55),
            new THREE.Vector3(-140, 0, -60),
            new THREE.Vector3(-220, 0, -140),
            new THREE.Vector3(-180, 0, -240),
            new THREE.Vector3(-140, 0, 80),
            new THREE.Vector3(-230, 0, 120),
            new THREE.Vector3(95, 0, -90),
            new THREE.Vector3(170, 0, -120),
            new THREE.Vector3(240, 0, -160),
            new THREE.Vector3(130, 0, -240),
            new THREE.Vector3(220, 0, -260),
            new THREE.Vector3(210, 0, 80),
            new THREE.Vector3(260, 0, 180),
            new THREE.Vector3(220, 0, 270),
            new THREE.Vector3(60, 0, 120),
            new THREE.Vector3(-75, 0, 165),
            new THREE.Vector3(-125, 0, 250),
            new THREE.Vector3(45, 0, 240),
            new THREE.Vector3(145, 0, 230),
            new THREE.Vector3(-280, 0, -40),
            new THREE.Vector3(310, 0, -40),
            new THREE.Vector3(0, 0, -260),
            new THREE.Vector3(0, 0, 260),
            new THREE.Vector3(-260, 0, 210),
            new THREE.Vector3(320, 0, 140)
        ];

        for (let i = 0; i < count; i++) {
            const spawnPos = spawns[i % spawns.length].clone();
            spawnPos.x += (Math.random() - 0.5) * 20;
            spawnPos.z += (Math.random() - 0.5) * 20;
            const gy = (this.map && typeof this.map.getGroundHeight === 'function')
                ? this.map.getGroundHeight(spawnPos.x, spawnPos.z)
                : 0;
            spawnPos.y = (typeof gy === 'number' && !isNaN(gy)) ? gy : 0;

            const name = BOT_NAMES[i % BOT_NAMES.length];
            const bot = new BotAi(this.scene, this.map, i, name, spawnPos);
            bot.inPlane = false;
            bot.isSkydiving = false;
            bot.isGrounded = true;
            bot.mesh.visible = true;
            this.bots.push(bot);
        }
    }

    update(dt, player) {
        for (const bot of this.bots) {
            bot.update(dt, player);
        }
    }

    updatePlaneDrops(flightProgress, planePos) {
        // Direct ground deployment active: all bots are active on the ground from match start
    }

    notifyGunshot(shotPos) {
        for (const bot of this.bots) {
            bot.hearGunshot(shotPos);
        }
    }

    getAliveCount() {
        return this.bots.filter(b => b.isAlive).length;
    }

    getLivingBots() {
        return this.bots.filter(b => b.isAlive);
    }
}

window.BotManager = BotManager;
