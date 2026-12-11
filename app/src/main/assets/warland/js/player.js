// War Land 3D - Advanced Third-Person Tactical Combat Controller (v5.0)
// 360-Degree Fluid Movement, Multi-Weapon Back/Hip Holstering, Fists Punch Melee & Parachute Skydive

class PlayerController {
    constructor(scene, camera, map) {
        this.scene = scene;
        this.camera = camera;
        this.map = map;

        // Player Stats
        this.maxHp = 200;
        this.hp = 200;
        this.maxArmor = 100;
        this.armor = 100;
        this.kills = 0;
        this.isAlive = true;

        // Ground Spawn State (Direct Island deployment without airplane drop for maximum smoothness)
        this.inPlane = false;
        this.isSkydiving = false;
        this.isParachuteOpen = false;
        this.skydiveSpeed = -32.0; // Crisp fast aerofoil freefall dive m/s
        this.parachuteGlideSpeed = -10.5; // Responsive Battle Royale parachute descent m/s
        this.position = new THREE.Vector3(0, 0, 28.0);
        if (this.map && typeof this.map.getGroundHeight === 'function') {
            const gy = this.map.getGroundHeight(0, 28.0);
            if (typeof gy === 'number' && !isNaN(gy)) {
                this.position.y = gy;
            }
        }
        this.velocity = new THREE.Vector3();

        // 360-Degree Character Heading & Camera Orbit
        this.rotationY = 0;          // Horizontal Camera Orbit Yaw
        this.pitch = 0.04;           // Vertical Camera Pitch
        this.characterYaw = 0;       // Smooth 360-Degree Model Facing Yaw
        this.posture = 'STAND';      // 'STAND', 'CROUCH', 'PRONE'
        this.isSprinting = false;
        this.autoRun = false;        // Auto-run continuously toward camera/screen direction
        this.animCycle = 0;          // Smooth continuous gait phase
        this.isGrounded = true;
        this.wasGrounded = true;
        this.lastAirVelY = 0;

        // ── SLIDING SYSTEM ───────────────────────────────────────────────────
        this.isSliding = false;
        this.slideTimer = 0;
        this.slideDuration = 1.1;    // seconds of slide
        this.slideSpeed = 14.5;      // peak slide speed m/s
        this.slideDirection = new THREE.Vector3();
        this.slideDecay = 0.85;      // speed decay per second
        this.slideCooldown = 0;      // prevent spam re-slide
        this.slideCooldownMax = 1.2;

        // Camera Framing Offsets
        this.cameraDistance = 3.6;
        this.cameraHeightOffset = 1.62;
        this.cameraTrauma = 0;
        this.isSwimming = false;
        this.swimTimer = 0;

        // Dynamic Recoil, ADS & Punch Melee
        this.recoilZ = 0;
        this.recoilPitch = 0;
        this.recoilYaw = 0;
        this.adsWeight = 0;
        this.currentWeaponId = 'FISTS';

        this.punchTimer = 0;
        this.punchArm = 0; // 0 = right arm, 1 = left arm
        this.lastPunchTime = 0;

        // Active Emote & Procedural Action Timers (for 11-joint articulated operative)
        this.activeEmote = null;
        this.emoteTimer = 0;
        this.reloadAnimTimer = 0;
        this.reloadAnimDuration = 1.6;
        this.grenadeAnimTimer = 0;
        this.hitAnimTimer = 0;
        this.deathAnimTimer = 0;

        // Sound Timing
        this.footstepTimer = 0;

        // Build 3D Character Mesh & Multi-Weapon Sockets
        this.mesh = new THREE.Group();
        this.mesh.rotation.order = 'YXZ'; // Apply 360° Y yaw first so pitch/roll tilt along character facing
        this.buildHumanoidModel();
        this.scene.add(this.mesh);

        // Initial holstered weapon setup
        setTimeout(() => {
            this.updateHolsteredWeapons();
        }, 150);
    }

    buildHumanoidModel() {
        const urlParams = new URLSearchParams(window.location.search);
        let charSkin = urlParams.get('skin') || localStorage.getItem('warland_skin') || localStorage.getItem('warland_equipped_skin') || window.activeSkinId || 'freya';
        if (charSkin === 'zane') charSkin = 'freya';
        let bModel = null;
        if (window.blenderAssetLoader) {
            bModel = window.blenderAssetLoader.createCharacterInstance(charSkin, { preferSkinned: true });
            if (bModel) {
                bModel.rotation.y = Math.PI; // Align CC3/Mixamo model facing -Z forward
                this.blenderModel = bModel;
                this.mesh.add(bModel);

                // Clean up any procedural limbs so they NEVER block the camera or float
                if (this.torso) { this.mesh.remove(this.torso); this.torso = null; }
                if (this.head) { this.mesh.remove(this.head); this.head = null; }
                if (this.armL) { this.mesh.remove(this.armL); this.armL = null; }
                if (this.armR) { this.mesh.remove(this.armR); this.armR = null; }
                if (this.leftLeg) { this.mesh.remove(this.leftLeg); this.leftLeg = null; }
                if (this.rightLeg) { this.mesh.remove(this.rightLeg); this.rightLeg = null; }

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

                const allBones = [
                    this.blenderPelvis, this.blenderTorso, this.blenderHead,
                    this.blenderArmL, this.blenderArmR, this.blenderForearmL, this.blenderForearmR,
                    this.blenderLegL, this.blenderLegR, this.blenderCalfL, this.blenderCalfR
                ];
                allBones.forEach(b => {
                    if (b) {
                        b.initialQuaternion = b.quaternion.clone();
                    }
                });

                if (window.animationSystem && bModel.userData && bModel.userData.hasSkinnedMesh) {
                    window.animationSystem.attachToCharacter(bModel);
                }
            }
        }

        // Procedural fallback if 3D model wasn't loaded
        if (!bModel) {
            const skinMat = new THREE.MeshLambertMaterial({ color: 0xFBBF24 });
            const shirtMat = new THREE.MeshStandardMaterial({ color: 0xDC2626, roughness: 0.6 });
            const pantsMat = new THREE.MeshStandardMaterial({ color: 0x1E293B, roughness: 0.7 });

            this.torso = new THREE.Mesh(new THREE.CylinderGeometry(0.24, 0.22, 0.75, 10), shirtMat);
            this.torso.position.y = 1.35;
            this.mesh.add(this.torso);

            this.head = new THREE.Mesh(new THREE.SphereGeometry(0.20, 12, 12), skinMat);
            this.head.position.y = 1.95;
            this.mesh.add(this.head);

            this.armL = new THREE.Mesh(new THREE.CylinderGeometry(0.07, 0.06, 0.60, 8), shirtMat);
            this.armL.position.set(-0.35, 1.35, 0);
            this.mesh.add(this.armL);

            this.armR = new THREE.Mesh(new THREE.CylinderGeometry(0.07, 0.06, 0.60, 8), shirtMat);
            this.armR.position.set(0.35, 1.35, 0);
            this.mesh.add(this.armR);

            this.leftLeg = new THREE.Mesh(new THREE.CylinderGeometry(0.09, 0.07, 0.85, 8), pantsMat);
            this.leftLeg.position.set(-0.16, 0.45, 0);
            this.mesh.add(this.leftLeg);

            this.rightLeg = new THREE.Mesh(new THREE.CylinderGeometry(0.09, 0.07, 0.85, 8), pantsMat);
            this.rightLeg.position.set(0.16, 0.45, 0);
            this.mesh.add(this.rightLeg);
        }

        // ── WEAPON & MOUNT SOCKETS ───────────────────────────────────────────
        // 1. Hand Mount (active weapon in 2 hands)
        this.weaponMount = new THREE.Group();
        this.weaponMount.position.set(0.12, 1.25, -0.32);
        this.mesh.add(this.weaponMount);

        // 2. Back Mount 1 (Primary Gun 1 holstered on back diagonally)
        this.backMount1 = new THREE.Group();
        this.backMount1.position.set(-0.06, 1.30, 0.16);
        this.backMount1.rotation.set(-0.25, 0, 0.72); // Barrel pointing up over right shoulder
        this.mesh.add(this.backMount1);

        // 3. Back Mount 2 (Primary Gun 2 holstered on back opposing diagonal)
        this.backMount2 = new THREE.Group();
        this.backMount2.position.set(0.06, 1.30, 0.16);
        this.backMount2.rotation.set(-0.25, 0, -0.72); // Barrel pointing up over left shoulder
        this.mesh.add(this.backMount2);

        // 4. Hip Mount (Pistol in side holster bag on right hip)
        this.holsterMount = new THREE.Group();
        this.holsterMount.position.set(0.20, 0.86, 0.04);
        this.holsterMount.rotation.set(0, 0, -0.15); // Snug against right hip
        this.mesh.add(this.holsterMount);

        // 5. Parachute & Tactical Waist Harness Mount (anchored cleanly at character waist)
        this.parachuteMount = new THREE.Group();
        this.parachuteMount.position.set(0, 0.95, 0);
        this.parachuteMount.visible = false;
        this.mesh.add(this.parachuteMount);

        // Attach Parachute 3D Model
        if (window.blenderAssetLoader) {
            const pModel = window.blenderAssetLoader.createParachuteInstance();
            if (pModel) {
                this.parachuteMount.add(pModel);
            }
        }

        // Overhead Emote Bubble Banner
        this.emoteBubble = new THREE.Group();
        this.emoteBubble.position.set(0, 2.3, 0);
        this.emoteBubble.visible = false;

        const bubbleCanvas = document.createElement('canvas');
        bubbleCanvas.width = 128;
        bubbleCanvas.height = 128;
        this.bubbleCtx = bubbleCanvas.getContext('2d');
        this.bubbleTexture = new THREE.CanvasTexture(bubbleCanvas);

        const bubbleMat = new THREE.SpriteMaterial({ map: this.bubbleTexture, transparent: true });
        this.bubbleSprite = new THREE.Sprite(bubbleMat);
        this.bubbleSprite.scale.set(1.2, 1.2, 1.2);
        this.emoteBubble.add(this.bubbleSprite);
        this.mesh.add(this.emoteBubble);
    }

    applySkin(charSkin) {
        if (!charSkin || charSkin === 'zane') charSkin = 'freya';
        window.activeSkinId = charSkin;
        localStorage.setItem('warland_skin', charSkin);

        if (this.blenderModel) {
            if (window.animationSystem) window.animationSystem.detachCharacter(this.blenderModel);
            this.mesh.remove(this.blenderModel);
            this.blenderModel = null;
        }

        // Clean up any procedural fallback meshes so they never coexist with 3D model
        if (this.torso) { this.mesh.remove(this.torso); this.torso = null; }
        if (this.head) { this.mesh.remove(this.head); this.head = null; }
        if (this.armL) { this.mesh.remove(this.armL); this.armL = null; }
        if (this.armR) { this.mesh.remove(this.armR); this.armR = null; }
        if (this.leftLeg) { this.mesh.remove(this.leftLeg); this.leftLeg = null; }
        if (this.rightLeg) { this.mesh.remove(this.rightLeg); this.rightLeg = null; }

        if (window.blenderAssetLoader) {
            const bModel = window.blenderAssetLoader.createCharacterInstance(charSkin, { preferSkinned: true });
            if (bModel) {
                bModel.rotation.y = Math.PI;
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

                const allBones = [
                    this.blenderPelvis, this.blenderTorso, this.blenderHead,
                    this.blenderArmL, this.blenderArmR, this.blenderForearmL, this.blenderForearmR,
                    this.blenderLegL, this.blenderLegR, this.blenderCalfL, this.blenderCalfR
                ];
                allBones.forEach(b => {
                    if (b) {
                        b.initialQuaternion = b.quaternion.clone();
                    }
                });

                if (window.animationSystem && bModel.userData && bModel.userData.hasSkinnedMesh) {
                    window.animationSystem.attachToCharacter(bModel);
                }
            }
        }
        this.updateHolsteredWeapons();
    }

    applyWeaponSkin(gunSkin) {
        if (!gunSkin) return;
        localStorage.setItem('warland_weapon_skin', gunSkin);
        this.updateHolsteredWeapons();
    }

    // ── MULTI-WEAPON HOLSTERING & DYNAMIC MESH UPDATES ────────────────────────
    updateHolsteredWeapons() {
        if (!window.inventory) return;

        // Clear all mount groups
        while (this.weaponMount.children.length > 0) this.weaponMount.remove(this.weaponMount.children[0]);
        while (this.backMount1.children.length > 0) this.backMount1.remove(this.backMount1.children[0]);
        while (this.backMount2.children.length > 0) this.backMount2.remove(this.backMount2.children[0]);
        while (this.holsterMount.children.length > 0) this.holsterMount.remove(this.holsterMount.children[0]);

        const loader = window.blenderAssetLoader;
        const activeSlot = window.inventory.activeSlot;
        const w0 = window.inventory.weapons[0]; // Fists
        const w1 = window.inventory.weapons[1]; // Primary 1
        const w2 = window.inventory.weapons[2]; // Primary 2
        const w3 = window.inventory.weapons[3]; // Pistol
        const equippedGunSkin = localStorage.getItem('warland_weapon_skin')
            || (window.warLandBridge && window.warLandBridge.equippedGunSkin)
            || 'war_gun_dragon_ak';

        // 1. Active Weapon in Hand (Slot 1, 2, or 3)
        if (activeSlot !== 0) {
            const activeWeapon = window.inventory.getActiveWeapon();
            if (activeWeapon && loader) {
                const gunMesh = loader.createWeaponInstance(activeWeapon.id, equippedGunSkin);
                if (gunMesh) {
                    this.gunMesh = gunMesh;
                    gunMesh.position.set(0, 0, 0);
                    gunMesh.rotation.set(Math.PI, Math.PI, Math.PI);
                    this.weaponMount.add(gunMesh);

                    // Muzzle Point & Dynamic Flash at tip of barrel
                    this.muzzlePoint = new THREE.Object3D();
                    const muzzleZ = (activeWeapon.id === 'DEAGLE') ? -0.28 : (activeWeapon.id === 'AWM' ? -0.85 : -0.66);
                    this.muzzlePoint.position.set(0, 0.015, muzzleZ);
                    this.weaponMount.add(this.muzzlePoint);

                    const flashMat = new THREE.MeshBasicMaterial({
                        color: 0xFDE047,
                        transparent: true,
                        opacity: 0,
                        blending: THREE.AdditiveBlending,
                        depthWrite: false
                    });
                    this.flashMesh = new THREE.Mesh(new THREE.OctahedronGeometry(0.16), flashMat);
                    this.flashMesh.position.copy(this.muzzlePoint.position);
                    this.flashMesh.visible = false;
                    this.weaponMount.add(this.flashMesh);
                    this.muzzleLight = null;
                }
            }
        } else {
            // Slot 0 (FISTS): No weapon in hand!
            this.gunMesh = null;
            this.muzzlePoint = null;
            this.flashMesh = null;
            this.muzzleLight = null;
        }

        // 2. Primary 1 Holstered on Back (when not active)
        if (w1 && activeSlot !== 1 && loader) {
            const backMesh1 = loader.createWeaponInstance(w1.id, equippedGunSkin);
            if (backMesh1) {
                backMesh1.position.set(0, 0, 0);
                backMesh1.rotation.set(0, 0, 0);
                this.backMount1.add(backMesh1);
            }
        }

        // 3. Primary 2 Holstered on Back (when not active)
        if (w2 && activeSlot !== 2 && loader) {
            const backMesh2 = loader.createWeaponInstance(w2.id, equippedGunSkin);
            if (backMesh2) {
                backMesh2.position.set(0, 0, 0);
                backMesh2.rotation.set(0, 0, 0);
                this.backMount2.add(backMesh2);
            }
        }

        // 4. Pistol Holstered on Right Hip (when not active)
        if (w3 && activeSlot !== 3 && loader) {
            const holsterMesh = loader.createWeaponInstance(w3.id, equippedGunSkin);
            if (holsterMesh) {
                holsterMesh.position.set(0, 0, 0);
                holsterMesh.rotation.set(Math.PI, 0, 0);
                this.holsterMount.add(holsterMesh);
            }
        }
    }

    // ── COMBAT / MELEE PUNCH ACTION ──────────────────────────────────────────
    onFireTriggered() {
        const weapon = window.inventory ? window.inventory.getActiveWeapon() : null;
        if (weapon && weapon.isMelee) {
            this.onPunchTriggered();
            return;
        }

        // Gun Recoil Kickback
        this.recoilZ = 0.07;
        this.recoilPitch = 0.12;
        this.recoilYaw = (Math.random() - 0.5) * 0.03;

        // Flash Muzzle (additive mesh flash — zero PointLight shader stalls)
        if (this.flashMesh && this.flashMesh.material) {
            this.flashMesh.visible = true;
            this.flashMesh.material.opacity = 0.95;
            this.flashMesh.scale.set(1.5, 1.5, 1.5);
            this.flashMesh.rotation.z = Math.random() * Math.PI * 2;
            clearTimeout(this._flashHideTimer);
            this._flashHideTimer = setTimeout(() => {
                if (this.flashMesh && this.flashMesh.material) {
                    this.flashMesh.material.opacity = 0;
                    this.flashMesh.visible = false;
                }
            }, 55);
        }
    }

    onPunchTriggered() {
        const now = performance.now() * 0.001;
        if (now - this.lastPunchTime < 0.28) return;
        this.lastPunchTime = now;

        this.punchTimer = 0.28;
        this.punchCombo = ((this.punchCombo || 0) + 1) % 3;
        this.punchArm = (this.punchCombo === 1) ? 1 : 0; // Alternate right / left punch; 3rd is heavy hook

        if (window.soundEngine) window.soundEngine.playPunch();

        // Punch Melee Hit Detection in Front (aligned with 360-deg character heading)
        if (window.gameEngine && window.gameEngine.botManager) {
            const facingYaw = (this.characterYaw !== undefined) ? this.characterYaw : this.rotationY;
            const fwd = new THREE.Vector3(0, 0, -1).applyAxisAngle(new THREE.Vector3(0, 1, 0), facingYaw);

            const myPos = this.position.clone();
            const baseDamage = (window.inventory && window.inventory.weapons[0]) ? window.inventory.weapons[0].damage : 25;
            const punchDamage = (this.punchCombo === 2) ? Math.round(baseDamage * 1.5) : baseDamage;

            for (const bot of window.gameEngine.botManager.bots) {
                if (!bot.isAlive) continue;
                const dist = myPos.distanceTo(bot.position);
                if (dist < 2.8) {
                    const toBot = new THREE.Vector3().subVectors(bot.position, myPos);
                    toBot.y = 0;
                    toBot.normalize();
                    const dot = fwd.dot(toBot);
                    if (dot > 0.35) { // In front within 140-degree tactical melee cone
                        bot.takeDamage(punchDamage, window.playerIgn || "Warrior_Pro", 'FISTS');
                        // Knockback bot backward slightly
                        bot.position.addScaledVector(fwd, 0.45);

                        if (window.soundEngine) window.soundEngine.playPunchHit();
                        if (window.gameEngine) {
                            window.gameEngine.spawnExplosionEffect(bot.position.clone().add(new THREE.Vector3(0, 1.2, 0)));
                        }
                        this.recoilPitch = 0.05; // Game-feel micro punch impact kick
                        break;
                    }
                }
            }
        }
    }

    triggerEmote(emoteType, options = {}) {
        const animSys = window.animationSystem;
        const canonicalId = (animSys && typeof animSys.normalizeEmoteId === 'function')
            ? animSys.normalizeEmoteId(emoteType)
            : (String(emoteType || '').startsWith('emote_') ? emoteType : 'emote_wave');

        const defaultGlyphs = {
            emote_wave: '👋',
            emote_heart: '❤️',
            emote_laugh: '😂',
            emote_dance: '🕺'
        };
        const rawStr = typeof emoteType === 'string' ? emoteType.trim() : '';
        const isRawEmoji = rawStr.length > 0 && !rawStr.startsWith('emote_') && !rawStr.startsWith('EMOTE_');
        const glyph = options.glyph || (isRawEmoji ? rawStr : (defaultGlyphs[canonicalId] || '⭐'));

        this.activeEmote = canonicalId;
        this.activeEmoteGlyph = glyph;
        this.emoteTimer = typeof options.duration === 'number' ? options.duration : 3.5;
        this.posture = 'STAND';
        if (this.emoteBubble) this.emoteBubble.visible = true;
        if (this.weaponMount) this.weaponMount.visible = false;

        if (this.bubbleCtx && this.bubbleTexture) {
            this.bubbleCtx.clearRect(0, 0, 128, 128);
            this.bubbleCtx.fillStyle = options.fromRemote ? 'rgba(30, 27, 75, 0.90)' : 'rgba(15, 23, 42, 0.85)';
            this.bubbleCtx.beginPath();
            this.bubbleCtx.arc(64, 64, 56, 0, Math.PI * 2);
            this.bubbleCtx.fill();
            this.bubbleCtx.lineWidth = 4;
            this.bubbleCtx.strokeStyle = options.fromRemote ? '#38BDF8' : '#F59E0B';
            this.bubbleCtx.stroke();

            this.bubbleCtx.font = '64px sans-serif';
            this.bubbleCtx.textAlign = 'center';
            this.bubbleCtx.textBaseline = 'middle';
            this.bubbleCtx.fillText(glyph, 64, 64);
            this.bubbleTexture.needsUpdate = true;
        }

        // Immediately snap/blend the skinned rig into the matching EMOTE_* animation clip
        if (this.hasAnimatedRig() && animSys) {
            const stateKey = typeof animSys.emoteToAnimationState === 'function'
                ? animSys.emoteToAnimationState(canonicalId)
                : 'EMOTE_WAVE';
            if (stateKey) {
                animSys.transitionTo(this.blenderModel, stateKey, { force: true, blendIn: 0.12 });
            }
        }

        // Broadcast to online room / P2P peers so other online players see the emote in real time!
        if (!options.fromRemote && window.gameEngine && typeof window.gameEngine.broadcastPlayerEmote === 'function') {
            window.gameEngine.broadcastPlayerEmote(canonicalId, glyph);
        }
    }

    onReloadStarted(reloadDuration = 1.6) {
        this.reloadAnimDuration = Math.max(0.6, reloadDuration || 1.6);
        this.reloadAnimTimer = Math.min(1.2, this.reloadAnimDuration * 0.75);
        if (this.hasAnimatedRig()) {
            window.animationSystem.triggerAction(this.blenderModel, 'RELOAD', null, Math.min(900, reloadDuration * 500));
        }
    }

    onThrowGrenade() {
        this.grenadeAnimTimer = 0.55;
        if (this.hasAnimatedRig()) {
            window.animationSystem.triggerAction(this.blenderModel, 'GRENADE_THROW', null, 580);
        }
    }

    hasAnimatedRig() {
        return !!(
            this.blenderModel &&
            this.blenderModel.userData &&
            this.blenderModel.userData.hasSkinnedMesh &&
            window.animationSystem &&
            window.animationSystem.isReady
        );
    }

    takeDamage(amount, isHeadshot = false) {
        if (!this.isAlive) return;
        let actualDamage = isHeadshot ? amount * 1.5 : amount;

        if (this.armor > 0) {
            const absorbed = actualDamage * 0.5;
            this.armor = Math.max(0, this.armor - absorbed);
            actualDamage -= absorbed;
        }

        this.hp = Math.max(0, this.hp - actualDamage);
        this.addCameraTrauma(isHeadshot ? 0.35 : 0.16);
        if (window.hud && typeof window.hud.flashDamage === 'function') window.hud.flashDamage();
        if (window.hud && typeof window.hud.updateHealthUi === 'function') window.hud.updateHealthUi();

        if (this.hp <= 0) {
            this.isAlive = false;
            this.deathAnimTimer = 1.6;
            if (this.hasAnimatedRig()) {
                window.animationSystem.triggerAction(
                    this.blenderModel,
                    this.posture === 'PRONE' ? 'DEATH_PRONE' : 'DEATH',
                    null,
                    2500
                );
            } else {
                this.animateLimbs(0.05, false, false, false, null);
            }
            if (window.gameEngine) window.gameEngine.onPlayerEliminated();
        } else if (actualDamage > 8 && !this.isSliding) {
            this.hitAnimTimer = 0.22;
            if (this.hasAnimatedRig()) {
                window.animationSystem.triggerAction(this.blenderModel, 'HIT', null, 180);
            }
        }
        if (window.hud) window.hud.updateHealthUi();
    }

    healMedkit() {
        if (this.hp >= this.maxHp) return false;
        this.hp = Math.min(this.maxHp, this.hp + 75);
        if (window.soundEngine) window.soundEngine.playMedkit();
        if (window.hud) window.hud.updateHealthUi();
        return true;
    }

    // ── AUTO-RUN (SCREEN-DIRECTED SPRINT TOGGLE) ─────────────────────────────
    setAutoRun(enabled) {
        this.autoRun = !!enabled;
        this.isSprinting = this.autoRun;
        if (this.autoRun && this.posture !== 'STAND') {
            this.posture = 'STAND';
            document.getElementById('btnCrouch')?.classList.remove('active');
            document.getElementById('btnProne')?.classList.remove('active');
        }
        document.getElementById('btnSprint')?.classList.toggle('active', this.autoRun);
    }

    // ── SLIDE ACTION ─────────────────────────────────────────────────────────
    startSlide() {
        if (!this.isGrounded) return;
        if (this.isSliding) return;
        if (this.isSwimming) return;
        if (this.posture === 'PRONE') return;
        if (this.slideCooldown > 0) return;

        // Must be moving reasonably fast to slide
        const hSpeed = Math.hypot(this.velocity.x, this.velocity.z);
        if (hSpeed < 3.0) return;

        this.isSliding = true;
        this.slideTimer = this.slideDuration;
        this.posture = 'CROUCH'; // Crouches during slide

        // Slide in current movement direction
        if (hSpeed > 0.1) {
            this.slideDirection.set(this.velocity.x / hSpeed, 0, this.velocity.z / hSpeed);
        } else {
            const fwd = new THREE.Vector3(0, 0, -1).applyAxisAngle(new THREE.Vector3(0, 1, 0), this.rotationY);
            this.slideDirection.copy(fwd);
        }

        if (window.soundEngine) window.soundEngine.playSlide && window.soundEngine.playSlide();

        // Trigger slide animation on skinned rig
        if (this.hasAnimatedRig()) {
            window.animationSystem.triggerAction(this.blenderModel, 'SLIDE', null, Math.round(this.slideDuration * 950));
        }

        const slideBtn = document.getElementById('btnSlide');
        if (slideBtn) slideBtn.classList.add('active');
    }

    endSlide() {
        if (!this.isSliding) return;
        this.isSliding = false;
        this.slideTimer = 0;
        this.slideCooldown = this.slideCooldownMax;
        this.posture = 'STAND';

        const slideBtn = document.getElementById('btnSlide');
        if (slideBtn) slideBtn.classList.remove('active');
    }

    jump() {
        if (this.inPlane) {
            this.ejectFromPlane();
            return;
        }
        if (this.isSkydiving && !this.isParachuteOpen) {
            this.deployParachute();
            return;
        }
        // Cancel slide on jump
        if (this.isSliding) this.endSlide();
        const canJump = (this.isGrounded || (this.coyoteTimer || 0) > 0) && !this.isSwimming;
        if (canJump && this.posture !== 'PRONE') {
            this.velocity.y = 8.6;
            this.isGrounded = false;
            this.wasGrounded = false;
            this.coyoteTimer = 0;
            this.jumpBufferTimer = 0;
            if (this.posture === 'CROUCH') this.posture = 'STAND';
            if (window.soundEngine && typeof window.soundEngine.playJump === 'function') window.soundEngine.playJump();
        } else if (!this.isGrounded && !this.isSwimming) {
            this.jumpBufferTimer = 0.15;
        }
    }

    ejectFromPlane() {
        if (!this.inPlane) return;
        this.inPlane = false;
        this.isSkydiving = true;
        this.isParachuteOpen = false;
        this.mesh.visible = true;
        this.velocity.set(0, -22.0, 0);

        if (window.gameEngine && window.gameEngine.planeEnd && window.gameEngine.planeStart) {
            const dir = new THREE.Vector3().subVectors(window.gameEngine.planeEnd, window.gameEngine.planeStart).normalize();
            this.rotationY = Math.atan2(dir.x, dir.z);
            this.characterYaw = this.rotationY;
        }

        document.getElementById('planeFlightHud')?.classList.add('hidden');
        document.getElementById('chuteDeployHud')?.classList.remove('hidden');
    }

    deployParachute() {
        if (!this.isSkydiving || this.isParachuteOpen) return;
        this.isParachuteOpen = true;
        this.parachuteMount.visible = true;
        this.velocity.y = this.parachuteGlideSpeed;

        const chuteHud = document.getElementById('chuteDeployHud');
        if (chuteHud) chuteHud.classList.add('hidden');
        const btn = document.getElementById('btnDeployChute');
        if (btn) {
            btn.style.display = 'none';
            btn.classList.add('hidden');
        }

        if (window.soundEngine) window.soundEngine.playParachuteOpen();
        if (window.hud) window.hud.hideParachutePrompt();
    }

    landOnGround() {
        this.isSkydiving = false;
        this.isParachuteOpen = false;
        this.parachuteMount.visible = false;
        this.isGrounded = true;
        this.velocity.set(0, 0, 0);
        this.mesh.rotation.x = 0;

        document.getElementById('planeFlightHud')?.classList.add('hidden');
        const chuteHud = document.getElementById('chuteDeployHud');
        if (chuteHud) chuteHud.classList.add('hidden');
        const btn = document.getElementById('btnDeployChute');
        if (btn) {
            btn.style.display = 'none';
            btn.classList.add('hidden');
        }

        if (window.soundEngine) window.soundEngine.playLandingThud();
        this.updateHolsteredWeapons();
        if (window.hud) {
            window.hud.updateWeaponUi();
            window.hud.hideParachutePrompt();
        }
    }

    // ── MAIN TICK UPDATE LOOP ────────────────────────────────────────────────
    update(dt, inputVector, isFiring, isAiming, activeWeapon) {
        if (!this.isAlive) return;

        // In-Plane Waiting Phase
        if (this.inPlane) {
            const pAlt = document.getElementById('planeAltText');
            if (pAlt) pAlt.textContent = Math.round(this.position.y) + 'm';
            return;
        }

        // Recoil spring recovery
        this.recoilZ = THREE.MathUtils.lerp(this.recoilZ, 0, dt * 14);
        this.recoilPitch = THREE.MathUtils.lerp(this.recoilPitch, 0, dt * 16);
        this.recoilYaw = THREE.MathUtils.lerp(this.recoilYaw, 0, dt * 16);

        // ADS transition weight
        const targetAds = isAiming ? 1.0 : 0.0;
        this.adsWeight = THREE.MathUtils.lerp(this.adsWeight, targetAds, dt * 12);

        // Punch & Procedural Action timers tick
        if (this.punchTimer > 0) {
            this.punchTimer = Math.max(0, this.punchTimer - dt);
        }
        if (this.reloadAnimTimer > 0) {
            this.reloadAnimTimer = Math.max(0, this.reloadAnimTimer - dt);
        }
        if (this.grenadeAnimTimer > 0) {
            this.grenadeAnimTimer = Math.max(0, this.grenadeAnimTimer - dt);
        }
        if (this.hitAnimTimer > 0) {
            this.hitAnimTimer = Math.max(0, this.hitAnimTimer - dt);
        }

        // Emote timer tick (cancels immediately on movement or firing for snappy combat!)
        if (this.activeEmote) {
            this.emoteTimer -= dt;
            if (this.emoteBubble) {
                this.emoteBubble.position.y = 2.34 + Math.sin(performance.now() * 0.007) * 0.08;
            }
            const movingNow = inputVector && (Math.abs(inputVector.x) > 0.18 || Math.abs(inputVector.y) > 0.18);
            if (this.emoteTimer <= 0 || movingNow || isFiring) {
                this.activeEmote = null;
                if (this.emoteBubble) this.emoteBubble.visible = false;
                if (this.weaponMount) this.weaponMount.visible = true;
            } else if (this.weaponMount) {
                this.weaponMount.visible = false;
            }
        } else if (this.weaponMount && !this.inPlane && !this.isSkydiving) {
            this.weaponMount.visible = true;
        }

        // Slide cooldown tick + visual HUD feedback (only touch DOM when state flips)
        if (this.slideCooldown > 0) {
            this.slideCooldown = Math.max(0, this.slideCooldown - dt);
        }
        const wantSlideCd = this.slideCooldown > 0 && !this.isSliding;
        if (this._lastSlideCdUi !== wantSlideCd) {
            this._lastSlideCdUi = wantSlideCd;
            const slideBtn = document.getElementById('btnSlide');
            if (slideBtn) slideBtn.classList.toggle('cooldown', wantSlideCd);
        }

        // Slide timer tick
        if (this.isSliding) {
            this.slideTimer -= dt;
            if (this.slideTimer <= 0) {
                this.endSlide();
            }
        }

        // Convert 2D input relative to camera orbit yaw (zero per-frame GC allocations)
        if (!this._tmpYAxis) {
            this._tmpYAxis = new THREE.Vector3(0, 1, 0);
            this._tmpFwd = new THREE.Vector3();
            this._tmpRight = new THREE.Vector3();
            this._tmpMoveDir = new THREE.Vector3();
        }
        const forward = this._tmpFwd.set(0, 0, -1).applyAxisAngle(this._tmpYAxis, this.rotationY);
        const right = this._tmpRight.set(1, 0, 0).applyAxisAngle(this._tmpYAxis, this.rotationY);
        const moveDir = this._tmpMoveDir.set(0, 0, 0);

        // Pulling joystick decisively backward cancels Auto-Run (Free Fire / PUBG UX)
        if (this.autoRun && inputVector.y < -0.35) {
            this.setAutoRun(false);
        }

        if (this.autoRun) {
            // Auto-Run always runs in the exact direction the screen/camera is facing!
            // If player lightly steers left/right on joystick, blend smoothly while keeping forward momentum.
            const effX = (Math.abs(inputVector.x) > 0.08) ? inputVector.x * 0.72 : 0;
            const effY = (inputVector.y > 0.1) ? Math.max(0.85, inputVector.y) : 1.0;
            moveDir.addScaledVector(forward, effY);
            moveDir.addScaledVector(right, effX);
            moveDir.normalize();
            this.isSprinting = true;
        } else if (inputVector.length() > 0.05) {
            moveDir.addScaledVector(forward, inputVector.y);
            moveDir.addScaledVector(right, inputVector.x);
            moveDir.normalize();
        }

        // ── 1. SKYDIVING & PARACHUTING MOVEMENT ──────────────────────────────
        if (this.isSkydiving) {
            const roundedAlt = Math.max(0, Math.round(this.position.y));
            if (this._lastSkydiveAlt !== roundedAlt) {
                this._lastSkydiveAlt = roundedAlt;
                const chuteAlt = document.getElementById('skydiveAltText');
                if (chuteAlt) chuteAlt.textContent = roundedAlt + 'm';
            }

            // Auto open parachute at altitude 36m
            if (this.position.y <= 36.0 && !this.isParachuteOpen) {
                this.deployParachute();
            }

            // Air steering
            const airSpeed = this.isParachuteOpen ? 12.5 : 22.0;
            this.velocity.x = moveDir.x * airSpeed;
            this.velocity.z = moveDir.z * airSpeed;

            // Descent speed
            const targetVy = this.isParachuteOpen ? this.parachuteGlideSpeed : this.skydiveSpeed;
            this.velocity.y = THREE.MathUtils.lerp(this.velocity.y, targetVy, dt * 5.0);

            if (!this._skyPrev) { this._skyPrev = new THREE.Vector3(); this._skyNext = new THREE.Vector3(); this._skyOut = new THREE.Vector3(); }
            this._skyPrev.copy(this.position);
            this._skyNext.set(
                this.position.x + this.velocity.x * dt,
                this.position.y + this.velocity.y * dt,
                this.position.z + this.velocity.z * dt
            );
            const skyCol = this.map.resolveCollision(this._skyPrev, this._skyNext, 0.42, 1.8, { out: this._skyOut, stepUp: 0.2 });
            this.position.copy(skyCol.position);

            // Smooth heading towards camera or steering direction
            this.characterYaw = this.rotationY;
            this.mesh.rotation.y = this.characterYaw;
            this.mesh.position.copy(this.position);

            // Aerodynamic tilt & subtle steering bank under parachute
            if (!this.isParachuteOpen) {
                this.mesh.rotation.x = -0.45; // Aerodynamic forward dive toward island
                this.mesh.rotation.z = THREE.MathUtils.lerp(this.mesh.rotation.z || 0, -inputVector.x * 0.25, dt * 6);
            } else {
                this.mesh.rotation.x = THREE.MathUtils.lerp(this.mesh.rotation.x || 0, -0.04, dt * 6);
                this.mesh.rotation.z = THREE.MathUtils.lerp(this.mesh.rotation.z || 0, -inputVector.x * 0.14, dt * 6);
            }

            // Animate skydiving / parachute pose (Mixamo rig or articulated fallback)
            if (this.hasAnimatedRig()) {
                window.animationSystem.update(dt, this.blenderModel, this, false, false);
            } else {
                this.animateLimbs(dt, false, false, false, activeWeapon);
            }

            // Ground touchdown check (probed from previous altitude so rooftops are never skipped)
            if (this.position.y <= skyCol.groundY + 0.1) {
                this.position.y = skyCol.groundY;
                this.landOnGround();
                this.wasGrounded = true;
                this.coyoteTimer = 0.12;
            }

            this.updateCamera(dt, isAiming, activeWeapon);
            return;
        }

        // ── WATER & SWIMMING DETECTION (Expanded 520m Island Shoreline) ─────
        const distFromCenter = Math.hypot(this.position.x, this.position.z);
        const inWater = (distFromCenter > 502 || this.position.y < -0.1) && this.position.y <= 0.25;
        if (inWater) {
            this.isSwimming = true;
            this.isGrounded = false;
            this.position.y = -0.32; // Floating at water surface
            this.velocity.y = 0;
            if (this.isSkydiving) {
                this.landOnGround();
            }
        } else if (distFromCenter <= 496 && this.position.y >= 0.0) {
            this.isSwimming = false;
        }

        // ── 2. GROUNDED TACTICAL COMBAT & 360-DEGREE MOVEMENT ─────────────────
        let baseSpeed = 7.5;
        if (this.isSwimming) baseSpeed = 3.6;
        else if (this.posture === 'CROUCH') baseSpeed = 4.0;
        else if (this.posture === 'PRONE') baseSpeed = 2.1;
        else if ((this.isSprinting || this.autoRun) && moveDir.length() > 0.1) baseSpeed = 12.2;

        if (isAiming) baseSpeed *= 0.55;

        // ── SLIDING MOVEMENT ─────────────────────────────────────────────────
        if (this.isSliding) {
            // Sliding uses decaying slide direction, ignoring joystick
            const slideProgress = 1.0 - (this.slideTimer / this.slideDuration);
            const currentSlideSpeed = this.slideSpeed * Math.pow(this.slideDecay, slideProgress * 6);
            this.velocity.x = this.slideDirection.x * currentSlideSpeed;
            this.velocity.z = this.slideDirection.z * currentSlideSpeed;

            // Slide character yaw locks to slide direction
            const targetHeading = Math.atan2(-this.slideDirection.x, -this.slideDirection.z);
            let angleDiff = (targetHeading - this.characterYaw) % (Math.PI * 2);
            if (angleDiff < -Math.PI) angleDiff += Math.PI * 2;
            if (angleDiff > Math.PI) angleDiff -= Math.PI * 2;
            this.characterYaw += angleDiff * Math.min(1.0, dt * 20);
        } else if (moveDir.length() > 0.05) {
            this.velocity.x = moveDir.x * baseSpeed;
            this.velocity.z = moveDir.z * baseSpeed;

            // 360-Degree Fluid Model Heading
            let targetHeading;
            if (isAiming || isFiring) {
                // When aiming or shooting, lock character directly to crosshair
                targetHeading = this.rotationY;
            } else {
                // When running freely, model turns 360 degrees to face moving direction!
                targetHeading = Math.atan2(-moveDir.x, -moveDir.z);
            }

            let angleDiff = (targetHeading - this.characterYaw) % (Math.PI * 2);
            if (angleDiff < -Math.PI) angleDiff += Math.PI * 2;
            if (angleDiff > Math.PI) angleDiff -= Math.PI * 2;
            this.characterYaw += angleDiff * Math.min(1.0, dt * 14);

            // Footstep audio
            this.footstepTimer += dt;
            const stepInterval = this.isSprinting ? 0.28 : 0.42;
            if (this.footstepTimer >= stepInterval && this.isGrounded && !this.isSwimming) {
                this.footstepTimer = 0;
                if (window.soundEngine) window.soundEngine.playFootstep();
            }
        } else {
            this.velocity.x = THREE.MathUtils.lerp(this.velocity.x, 0, dt * 15);
            this.velocity.z = THREE.MathUtils.lerp(this.velocity.z, 0, dt * 15);
            this.footstepTimer = 0;

            // When stationary, smoothly turn character to face where camera looks
            const targetHeading = this.rotationY;
            let angleDiff = (targetHeading - this.characterYaw) % (Math.PI * 2);
            if (angleDiff < -Math.PI) angleDiff += Math.PI * 2;
            if (angleDiff > Math.PI) angleDiff -= Math.PI * 2;
            const turnRate = (isAiming || isFiring) ? 18.0 : 8.0;
            this.characterYaw += angleDiff * Math.min(1.0, dt * turnRate);
        }

        // Gravity (only on dry land) with terminal velocity clamp
        if (!this.isSwimming) {
            this.velocity.y -= 25.0 * dt;
            if (this.velocity.y < -55) this.velocity.y = -55;
        }

        // Swept capsule collision (sub-stepped, slides along walls, oriented Gloo Walls, rocks)
        if (!this._tmpNextPos) this._tmpNextPos = new THREE.Vector3();
        if (!this._tmpResolved) this._tmpResolved = new THREE.Vector3();
        const nextPos = this._tmpNextPos.set(
            this.position.x + this.velocity.x * dt,
            this.position.y + this.velocity.y * dt,
            this.position.z + this.velocity.z * dt
        );

        const colResult = this.map.resolveCollision(this.position, nextPos, 0.42, 1.8, {
            out: this._tmpResolved,
            stepUp: this.isGrounded ? 0.55 : 0.32
        });
        this.position.copy(colResult.position);

        // Head bump against slabs / lintels while jumping
        if (colResult.ceilingY < 900 && (this.position.y + 1.8) >= colResult.ceilingY && this.velocity.y > 0) {
            this.position.y = colResult.ceilingY - 1.82;
            this.velocity.y = 0;
        }

        if (!this.isSwimming) {
            const g = colResult.groundY;
            const falling = this.velocity.y <= 0;
            if (this.position.y <= g) {
                if (!this.wasGrounded && this.lastAirVelY < -9.5) {
                    if (window.soundEngine) window.soundEngine.playLandingThud();
                    if (this.hasAnimatedRig() && !this.isSliding && this.lastAirVelY < -12.0) {
                        window.animationSystem.triggerAction(this.blenderModel, 'LAND', null, 240);
                    }
                    if (this.lastAirVelY < -16) this.addCameraTrauma(Math.min(0.35, (-this.lastAirVelY - 16) * 0.03 + 0.1));
                }
                this.position.y = g;
                this.velocity.y = 0;
                this.isGrounded = true;
                this.lastAirVelY = 0;
                this.coyoteTimer = 0.12;
            } else if (this.wasGrounded && falling && (this.position.y - g) < 0.6) {
                // Ground snapping: glide smoothly down stairs, ramps & curbs instead of hopping
                this.position.y = g;
                this.velocity.y = 0;
                this.isGrounded = true;
                this.coyoteTimer = 0.12;
            } else {
                this.isGrounded = false;
                this.lastAirVelY = this.velocity.y;
                this.coyoteTimer = Math.max(0, (this.coyoteTimer || 0) - dt);
            }
        }
        // Buffered jump (pressed slightly before landing)
        if (this.jumpBufferTimer > 0) {
            this.jumpBufferTimer -= dt;
            if (this.isGrounded) { this.jumpBufferTimer = 0; this.jump(); }
        }
        this.wasGrounded = this.isGrounded;

        const useRig = this.hasAnimatedRig();
        const isArticulated = !!(this.blenderModel && this.blenderModel.userData && this.blenderModel.userData.isArticulatedOperative);
        const isMovingNow = Math.hypot(this.velocity.x, this.velocity.z) > 0.45;
        const tAnim = performance.now() * 0.008;

        // Ground-locked mesh transform: keep boots cleanly planted on terrain!
        this.mesh.scale.set(1.0, 1.0, 1.0);
        this.mesh.position.copy(this.position);

        if (this.isSwimming) {
            this.mesh.position.y = useRig ? -0.45 : -0.32;
            this.mesh.rotation.set(useRig ? 0 : -1.25, this.characterYaw, 0);
            this.cameraHeightOffset = 0.85;
        } else if (this.isSliding) {
            if (useRig || isArticulated) {
                this.mesh.position.y = this.position.y;
                this.mesh.rotation.set(0, this.characterYaw, 0);
            } else {
                this.mesh.position.y = this.position.y - 0.46;
                this.mesh.rotation.set(-0.32, this.characterYaw, 0);
            }
            this.cameraHeightOffset = 0.92;
        } else if (this.posture === 'PRONE') {
            if (useRig) {
                this.mesh.position.y = this.position.y;
                this.mesh.rotation.set(0, this.characterYaw, 0);
            } else {
                this.mesh.position.y = this.position.y + 0.16;
                this.mesh.rotation.set(-Math.PI / 2 + 0.08, this.characterYaw, 0);
            }
            this.cameraHeightOffset = 0.50;
        } else if (this.posture === 'CROUCH') {
            if (useRig || isArticulated) {
                this.mesh.position.y = this.position.y;
                this.mesh.rotation.set(0, this.characterYaw, 0);
            } else {
                this.mesh.scale.set(1.0, 0.78, 1.0);
                this.mesh.position.y = this.position.y;
                this.mesh.rotation.set(-0.10, this.characterYaw, 0);
            }
            this.cameraHeightOffset = 1.12;
        } else {
            if (!useRig && !isArticulated && isMovingNow && this.isGrounded) {
                const freq = this.isSprinting ? 2.1 : 1.4;
                const bob = Math.abs(Math.sin(tAnim * freq)) * (this.isSprinting ? 0.07 : 0.045);
                const sway = Math.sin(tAnim * freq) * (this.isSprinting ? 0.05 : 0.03);
                this.mesh.position.y = this.position.y + bob;
                this.mesh.rotation.set(this.isSprinting ? -0.10 : -0.04, this.characterYaw, sway);
            } else {
                this.mesh.rotation.set(0, this.characterYaw, 0);
            }
            this.cameraHeightOffset = 1.58;
        }

        // ── ANIMATION SYSTEM UPDATE (GLB clip-based state machine vs full 11-joint procedural) ──
        this.isArmed = !!(activeWeapon && !activeWeapon.isMelee);
        if (useRig) {
            window.animationSystem.update(dt, this.blenderModel, this, isFiring, isAiming);
            this.updateWeaponMount(isFiring, isAiming, activeWeapon, isMovingNow);
        } else {
            this.animateLimbs(dt, isMovingNow, isFiring, isAiming, activeWeapon);
        }

        // Update Camera
        this.updateCamera(dt, isAiming, activeWeapon);
    }

    updateWeaponMount(isFiring, isAiming, activeWeapon, isMoving) {
        const time = performance.now() * 0.008;
        const isFistActive = !activeWeapon || activeWeapon.isMelee;
        if (!isFistActive && this.weaponMount) {
            const isPistol = (activeWeapon && activeWeapon.id === 'DEAGLE');
            const speed = Math.hypot(this.velocity.x, this.velocity.z);
            const isFreeRunning = isMoving && this.isGrounded && !isAiming && !isFiring && this.posture === 'STAND' && speed > 5.2;

            // Posture-aware mount height so weapon sits cleanly in crouched/prone hands
            const postureBaseY = (this.posture === 'PRONE') ? 0.36 : ((this.posture === 'CROUCH') ? 0.86 : 1.20);
            const hipX = isPistol ? 0.08 : (isFreeRunning ? 0.04 : 0.12);
            const hipY = isFreeRunning ? (postureBaseY - 0.12) : postureBaseY;
            const hipZ = isPistol ? -0.28 : (isFreeRunning ? -0.28 : -0.34);

            const adsX = 0.00;
            const adsY = postureBaseY + 0.06;
            const adsZ = isPistol ? -0.32 : -0.40;

            const currentX = THREE.MathUtils.lerp(hipX, adsX, this.adsWeight);
            const currentY = THREE.MathUtils.lerp(hipY, adsY, this.adsWeight);
            const currentZ = THREE.MathUtils.lerp(hipZ, adsZ, this.adsWeight);

            let swayX = 0, swayY = 0;
            if (isMoving && this.isGrounded) {
                const swayDamp = (1.0 - this.adsWeight * 0.8);
                swayX = Math.sin(time * 0.9) * (isFreeRunning ? 0.045 : 0.02) * swayDamp;
                swayY = Math.abs(Math.cos(time * 1.8)) * (isFreeRunning ? 0.032 : 0.015) * swayDamp;
            }

            this.weaponMount.position.set(
                currentX + swayX + this.recoilYaw,
                currentY + swayY,
                currentZ + this.recoilZ
            );

            // Tilt rifle diagonally across chest in low-ready carry when running/sprinting freely
            const carryYawOffset = isFreeRunning ? (Math.PI + 0.62) : Math.PI;
            const carryPitch = isFreeRunning ? -0.24 : (this.pitch - this.recoilPitch);
            const carryRoll = isFreeRunning ? 0.28 : 0;
            this.weaponMount.rotation.set(carryPitch, carryYawOffset, carryRoll);
        }
    }

    _lerpBoneEuler(bone, rx, ry, rz, lerpFactor) {
        if (!bone) return;
        const t = Math.min(1.0, lerpFactor);
        bone.rotation.x = THREE.MathUtils.lerp(bone.rotation.x, rx, t);
        bone.rotation.y = THREE.MathUtils.lerp(bone.rotation.y, ry, t);
        bone.rotation.z = THREE.MathUtils.lerp(bone.rotation.z, rz, t);
    }

    animateLimbs(dt, isMoving, isFiring, isAiming, activeWeapon) {
        const safeDt = Math.min(dt || 0.016, 0.05);
        const time = performance.now() * 0.001;
        const speed = Math.hypot(this.velocity.x, this.velocity.z);
        const sprinting = (this.isSprinting || this.autoRun) && speed > 6.0 && this.posture === 'STAND' && !isAiming;

        // Smooth continuous gait cycle phase (zero jump when changing speed!)
        if (isMoving && this.isGrounded && !this.isSwimming) {
            const rate = this.posture === 'PRONE' ? 6.5 : (this.posture === 'CROUCH' ? 7.0 : (sprinting ? 11.8 : 8.4));
            this.animCycle += safeDt * rate;
        } else if (this.isSwimming) {
            this.animCycle += safeDt * (isMoving ? 7.2 : 3.2);
        }
        const phase = this.animCycle;
        const s = Math.sin(phase);
        const c = Math.cos(phase);
        const blend = safeDt * 14.0;

        const pelvis = this.blenderPelvis;
        const torso = this.blenderTorso;
        const head = this.blenderHead;
        const armL = this.blenderArmL;
        const foreL = this.blenderForearmL;
        const armR = this.blenderArmR;
        const foreR = this.blenderForearmR;
        const legL = this.blenderLegL;
        const calfL = this.blenderCalfL;
        const legR = this.blenderLegR;
        const calfR = this.blenderCalfR;

        const restPelvisY = (pelvis && pelvis.userData && pelvis.userData.restY) ? pelvis.userData.restY : 0.86;
        const isFistActive = !activeWeapon || activeWeapon.isMelee;

        // Helper for weapon mount updates
        const updateWeaponVisuals = (gunBobY, gunSwayX, sprintCarry) => {
            if (isFistActive || !this.weaponMount) return;
            const isPistol = (activeWeapon && activeWeapon.id === 'DEAGLE');
            let hipX = isPistol ? 0.08 : 0.12;
            let hipY = (this.posture === 'CROUCH') ? 0.94 : (this.posture === 'PRONE' ? 0.45 : 1.20);
            let hipZ = isPistol ? -0.28 : -0.35;
            let rotX = this.pitch - this.recoilPitch;
            let rotY = Math.PI;
            let rotZ = 0;

            if (sprintCarry && !isFiring && !isAiming) {
                // Tactical across-chest rifle carry while sprinting / auto-running
                hipX = 0.05;
                hipY = 1.14;
                hipZ = -0.30;
                rotX = 0.18;
                rotY = Math.PI + 0.52;
                rotZ = -0.18;
            } else {
                const adsX = 0.00;
                const adsY = (this.posture === 'CROUCH') ? 1.00 : 1.28;
                const adsZ = isPistol ? -0.32 : -0.40;
                hipX = THREE.MathUtils.lerp(hipX, adsX, this.adsWeight);
                hipY = THREE.MathUtils.lerp(hipY, adsY, this.adsWeight);
                hipZ = THREE.MathUtils.lerp(hipZ, adsZ, this.adsWeight);
            }

            const swayDamp = 1.0 - this.adsWeight * 0.8;
            this.weaponMount.position.set(
                hipX + gunSwayX * swayDamp + this.recoilYaw,
                hipY + gunBobY * swayDamp,
                hipZ + this.recoilZ
            );
            this.weaponMount.rotation.set(rotX, rotY, rotZ);
        };

        // 0. SKYDIVING & PARACHUTING ANIMATIONS
        if (this.isSkydiving) {
            if (pelvis) pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, restPelvisY, blend);
            if (!this.isParachuteOpen) {
                // Aerodynamic freefall dive pose with live wind flutter
                const flutter = Math.sin(time * 14.0) * 0.12;
                this._lerpBoneEuler(pelvis, 0, 0, 0, blend);
                this._lerpBoneEuler(torso, -0.25, 0, 0, blend);
                this._lerpBoneEuler(head, -0.45, 0, 0, blend);
                this._lerpBoneEuler(armL, -0.45 + flutter, 0, 0.72, blend);
                this._lerpBoneEuler(foreL, -0.65, 0, 0, blend);
                this._lerpBoneEuler(armR, -0.45 - flutter, 0, -0.72, blend);
                this._lerpBoneEuler(foreR, -0.65, 0, 0, blend);
                this._lerpBoneEuler(legL, 0.25 + flutter * 0.6, 0, 0.18, blend);
                this._lerpBoneEuler(calfL, 0.75, 0, 0, blend);
                this._lerpBoneEuler(legR, 0.25 - flutter * 0.6, 0, -0.18, blend);
                this._lerpBoneEuler(calfR, 0.75, 0, 0, blend);
            } else {
                // Under Parachute Canopy: arms raised holding risers, legs dangling
                const sway = Math.sin(time * 2.8) * 0.12;
                this._lerpBoneEuler(pelvis, 0, 0, sway * 0.3, blend);
                this._lerpBoneEuler(torso, 0.05, 0, 0, blend);
                this._lerpBoneEuler(head, 0.10, 0, 0, blend);
                this._lerpBoneEuler(armL, -2.55, 0, 0.28, blend);
                this._lerpBoneEuler(foreL, -0.35, 0, 0, blend);
                this._lerpBoneEuler(armR, -2.55, 0, -0.28, blend);
                this._lerpBoneEuler(foreR, -0.35, 0, 0, blend);
                this._lerpBoneEuler(legL, -0.18 + sway, 0, 0.05, blend);
                this._lerpBoneEuler(calfL, 0.42, 0, 0, blend);
                this._lerpBoneEuler(legR, -0.26 - sway, 0, -0.05, blend);
                this._lerpBoneEuler(calfR, 0.52, 0, 0, blend);
            }
            return;
        }

        // 1. EMOTES (distinct per-emote animations for procedural fallback rig)
        if (this.activeEmote) {
            if (pelvis) pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, restPelvisY, blend);
            if (this.activeEmote === 'emote_wave') {
                this._lerpBoneEuler(torso, 0, -0.12, 0, blend);
                this._lerpBoneEuler(head, -0.05, 0, 0.14, blend);
                this._lerpBoneEuler(armR, -2.55, 0, -0.35 + Math.sin(time * 11.0) * 0.35, blend);
                this._lerpBoneEuler(foreR, -0.55 + Math.sin(time * 11.0) * 0.35, 0, 0, blend);
                this._lerpBoneEuler(armL, -0.08, 0, 0.08, blend);
                this._lerpBoneEuler(foreL, -0.22, 0, 0, blend);
                this._lerpBoneEuler(legL, 0, 0, 0.04, blend);
                this._lerpBoneEuler(calfL, 0.05, 0, 0, blend);
                this._lerpBoneEuler(legR, 0, 0, -0.04, blend);
                this._lerpBoneEuler(calfR, 0.05, 0, 0, blend);
            } else if (this.activeEmote === 'emote_heart') {
                const sway = Math.sin(time * 4.5) * 0.10;
                this._lerpBoneEuler(torso, -0.05, 0, sway, blend);
                this._lerpBoneEuler(head, -0.06, 0, -sway, blend);
                this._lerpBoneEuler(armL, -2.55, 0, 0.42, blend);
                this._lerpBoneEuler(foreL, -1.25, 0, -0.45, blend);
                this._lerpBoneEuler(armR, -2.55, 0, -0.42, blend);
                this._lerpBoneEuler(foreR, -1.25, 0, 0.45, blend);
                this._lerpBoneEuler(legL, -0.06, 0, 0.06, blend);
                this._lerpBoneEuler(calfL, 0.12, 0, 0, blend);
                this._lerpBoneEuler(legR, -0.06, 0, -0.06, blend);
                this._lerpBoneEuler(calfR, 0.12, 0, 0, blend);
            } else if (this.activeEmote === 'emote_laugh') {
                const chuckle = Math.sin(time * 14.0);
                if (pelvis) pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, restPelvisY - 0.05 - Math.abs(chuckle) * 0.04, blend);
                this._lerpBoneEuler(torso, -0.26 + chuckle * 0.08, chuckle * 0.08, 0, blend);
                this._lerpBoneEuler(head, -0.42 + chuckle * 0.10, 0, 0, blend);
                this._lerpBoneEuler(armL, -0.65, 0.35, 0.12, blend);
                this._lerpBoneEuler(foreL, -1.25, 0, 0, blend);
                this._lerpBoneEuler(armR, -0.65, -0.35, -0.12, blend);
                this._lerpBoneEuler(foreR, -1.25, 0, 0, blend);
                this._lerpBoneEuler(legL, -0.22, 0, 0.08, blend);
                this._lerpBoneEuler(calfL, 0.42, 0, 0, blend);
                this._lerpBoneEuler(legR, -0.22, 0, -0.08, blend);
                this._lerpBoneEuler(calfR, 0.42, 0, 0, blend);
            } else {
                const groove = Math.sin(time * 8.5);
                const bounce = Math.abs(Math.sin(time * 8.5)) * 0.08;
                if (pelvis) pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, restPelvisY - bounce, blend);
                this._lerpBoneEuler(torso, 0.06, groove * 0.28, groove * 0.12, blend);
                this._lerpBoneEuler(armL, -1.1 + groove * 0.6, 0, 0.35, blend);
                this._lerpBoneEuler(foreL, -1.1, 0, 0, blend);
                this._lerpBoneEuler(armR, -1.1 - groove * 0.6, 0, -0.35, blend);
                this._lerpBoneEuler(foreR, -1.1, 0, 0, blend);
                this._lerpBoneEuler(legL, groove * 0.32, 0, 0.08, blend);
                this._lerpBoneEuler(calfL, Math.max(0, -groove * 0.5) + 0.15, 0, 0, blend);
                this._lerpBoneEuler(legR, -groove * 0.32, 0, -0.08, blend);
                this._lerpBoneEuler(calfR, Math.max(0, groove * 0.5) + 0.15, 0, 0, blend);
            }
            return;
        }

        // 2. TACTICAL SLIDE (athletic low baseball/tactical slide!)
        if (this.isSliding) {
            if (pelvis) pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, 0.40, blend * 1.4);
            this._lerpBoneEuler(pelvis, -0.22, 0.18, 0, blend);
            this._lerpBoneEuler(torso, -0.36, -0.12, 0, blend);
            this._lerpBoneEuler(head, 0.45, 0, 0, blend);
            // Lead left leg extended forward, trailing right leg tucked beneath
            this._lerpBoneEuler(legL, -1.18, 0, 0.08, blend);
            this._lerpBoneEuler(calfL, 0.28, 0, 0, blend);
            this._lerpBoneEuler(legR, 0.32, 0, -0.18, blend);
            this._lerpBoneEuler(calfR, 1.55, 0, 0, blend);
            this._lerpBoneEuler(armL, -0.65, 0, 0.35, blend);
            this._lerpBoneEuler(foreL, -0.75, 0, 0, blend);
            this._lerpBoneEuler(armR, 0.35, 0, -0.45, blend);
            this._lerpBoneEuler(foreR, -0.55, 0, 0, blend);
            updateWeaponVisuals(-0.28, 0, false);
            return;
        }

        // 3. SWIMMING (freestyle strokes + flutter kick)
        if (this.isSwimming) {
            if (pelvis) pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, restPelvisY, blend);
            this._lerpBoneEuler(pelvis, 0, s * 0.18, 0, blend);
            this._lerpBoneEuler(torso, 0.1, -s * 0.15, 0, blend);
            this._lerpBoneEuler(head, -0.45, 0, 0, blend);
            this._lerpBoneEuler(armL, -1.6 + s * 0.9, 0, 0.25 + c * 0.18, blend);
            this._lerpBoneEuler(foreL, -0.75 - Math.max(0, c) * 0.45, 0, 0, blend);
            this._lerpBoneEuler(armR, -1.6 - s * 0.9, 0, -0.25 - c * 0.18, blend);
            this._lerpBoneEuler(foreR, -0.75 - Math.max(0, -c) * 0.45, 0, 0, blend);
            const kick = Math.sin(phase * 1.8) * 0.42;
            this._lerpBoneEuler(legL, kick, 0, 0.06, blend);
            this._lerpBoneEuler(calfL, 0.25 + Math.max(0, -kick) * 0.5, 0, 0, blend);
            this._lerpBoneEuler(legR, -kick, 0, -0.06, blend);
            this._lerpBoneEuler(calfR, 0.25 + Math.max(0, kick) * 0.5, 0, 0, blend);
            if (this.weaponMount) {
                this.weaponMount.position.set(0.12, 0.95, -0.2);
                this.weaponMount.rotation.set(-1.25, Math.PI, 0);
            }
            return;
        }

        // 4. LOWER BODY & PELVIS (Standing / Walk / Sprint / Crouch / Prone / Jump)
        let targetPelvisY = restPelvisY;
        let torsoLeanX = 0.0;
        let torsoTwistY = 0.0;
        let torsoRollZ = 0.0;

        if (!this.isGrounded) {
            // Athletic mid-air jump tuck
            targetPelvisY = restPelvisY + 0.04;
            torsoLeanX = 0.14;
            this._lerpBoneEuler(pelvis, 0, 0, 0, blend);
            this._lerpBoneEuler(legL, -0.58, 0, 0.06, blend);
            this._lerpBoneEuler(calfL, 0.95, 0, 0, blend);
            this._lerpBoneEuler(legR, -0.28, 0, -0.06, blend);
            this._lerpBoneEuler(calfR, 0.65, 0, 0, blend);
        } else if (this.posture === 'PRONE') {
            targetPelvisY = restPelvisY;
            if (isMoving) {
                this._lerpBoneEuler(pelvis, 0, s * 0.15, 0, blend);
                this._lerpBoneEuler(legL, -0.22 + s * 0.35, 0, 0.14, blend);
                this._lerpBoneEuler(calfL, 0.45 + Math.max(0, -s) * 0.45, 0, 0, blend);
                this._lerpBoneEuler(legR, -0.22 - s * 0.35, 0, -0.14, blend);
                this._lerpBoneEuler(calfR, 0.45 + Math.max(0, s) * 0.45, 0, 0, blend);
            } else {
                this._lerpBoneEuler(pelvis, 0, 0, 0, blend);
                this._lerpBoneEuler(legL, 0.05, 0, 0.12, blend);
                this._lerpBoneEuler(calfL, 0.12, 0, 0, blend);
                this._lerpBoneEuler(legR, 0.05, 0, -0.12, blend);
                this._lerpBoneEuler(calfR, 0.12, 0, 0, blend);
            }
        } else if (this.posture === 'CROUCH') {
            targetPelvisY = 0.62 + (isMoving ? Math.abs(s) * 0.03 : 0);
            torsoLeanX = 0.28;
            if (isMoving) {
                const stride = s * 0.38;
                torsoTwistY = -s * 0.10;
                this._lerpBoneEuler(pelvis, 0, s * 0.08, 0, blend);
                this._lerpBoneEuler(legL, -0.82 + stride, 0, 0.08, blend);
                this._lerpBoneEuler(calfL, 1.32 + Math.max(0, c) * 0.35, 0, 0, blend);
                this._lerpBoneEuler(legR, -0.82 - stride, 0, -0.08, blend);
                this._lerpBoneEuler(calfR, 1.32 + Math.max(0, -c) * 0.35, 0, 0, blend);
            } else {
                this._lerpBoneEuler(pelvis, 0, 0.08, 0, blend);
                this._lerpBoneEuler(legL, -0.88, 0, 0.10, blend);
                this._lerpBoneEuler(calfL, 1.38, 0, 0, blend);
                this._lerpBoneEuler(legR, -0.72, 0, -0.10, blend);
                this._lerpBoneEuler(calfR, 1.24, 0, 0, blend);
            }
        } else if (isMoving) {
            // Dynamic Standing Walk & Athletic Sprint!
            const strideAmp = sprinting ? 0.84 : 0.54;
            const kneeLiftAmp = sprinting ? 1.18 : 0.72;
            const bounceAmp = sprinting ? 0.068 : 0.036;

            targetPelvisY = restPelvisY + Math.abs(s) * bounceAmp - (sprinting ? 0.04 : 0.01);
            torsoLeanX = sprinting ? 0.24 : 0.10;
            torsoTwistY = -s * (sprinting ? 0.18 : 0.11);
            torsoRollZ = c * (sprinting ? 0.045 : 0.025);

            // Thighs swing cleanly forward (-X) and backward (+X)
            const thighL = s * strideAmp;
            const thighR = -s * strideAmp;
            // Knees bend backward (+X) dynamically during swing-through phase
            const kneeL = Math.max(0, c) * kneeLiftAmp + (sprinting ? 0.16 : 0.08);
            const kneeR = Math.max(0, -c) * kneeLiftAmp + (sprinting ? 0.16 : 0.08);

            this._lerpBoneEuler(pelvis, 0, s * (sprinting ? 0.10 : 0.06), -torsoRollZ * 0.5, blend);
            this._lerpBoneEuler(legL, thighL, 0, 0.03, blend);
            this._lerpBoneEuler(calfL, kneeL, 0, 0, blend);
            this._lerpBoneEuler(legR, thighR, 0, -0.03, blend);
            this._lerpBoneEuler(calfR, kneeR, 0, 0, blend);
        } else {
            // Relaxed Athletic Combat Idle (breathing + natural stance, ZERO T-pose!)
            const breath = Math.sin(time * 2.2);
            targetPelvisY = restPelvisY + breath * 0.008;
            torsoLeanX = 0.03 + breath * 0.015;
            torsoTwistY = isFistActive ? 0.0 : -0.10;
            this._lerpBoneEuler(pelvis, 0, isFistActive ? 0.0 : 0.08, 0, blend * 0.8);
            this._lerpBoneEuler(legL, -0.05, 0, 0.06, blend * 0.8);
            this._lerpBoneEuler(calfL, 0.08, 0, 0, blend * 0.8);
            this._lerpBoneEuler(legR, 0.06, 0, -0.06, blend * 0.8);
            this._lerpBoneEuler(calfR, 0.06, 0, 0, blend * 0.8);
        }

        if (pelvis) {
            pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, targetPelvisY, blend);
        }

        // 5. UPPER BODY (ARMS, ELBOWS, TORSO & WEAPON GRIP)
        if (isFistActive) {
            if (this.punchTimer > 0) {
                // Explosive Punch Combo (Left Jab / Right Cross / Heavy Hook with Torso Twist!)
                const punchProg = 1.0 - (this.punchTimer / 0.28);
                const thrust = Math.sin(punchProg * Math.PI);
                if (this.punchArm === 0) {
                    torsoTwistY += thrust * 0.42;
                    this._lerpBoneEuler(armR, -1.52 - thrust * 0.25, 0.15, -0.10, blend * 1.8);
                    this._lerpBoneEuler(foreR, -0.25 + thrust * 0.15, 0, 0, blend * 1.8);
                    this._lerpBoneEuler(armL, -0.85, -0.20, 0.22, blend * 1.5);
                    this._lerpBoneEuler(foreL, -1.35, 0, 0, blend * 1.5);
                } else {
                    torsoTwistY -= thrust * 0.42;
                    this._lerpBoneEuler(armL, -1.52 - thrust * 0.25, -0.15, 0.10, blend * 1.8);
                    this._lerpBoneEuler(foreL, -0.25 + thrust * 0.15, 0, 0, blend * 1.8);
                    this._lerpBoneEuler(armR, -0.85, 0.20, -0.22, blend * 1.5);
                    this._lerpBoneEuler(foreR, -1.35, 0, 0, blend * 1.5);
                }
            } else if (this.posture === 'PRONE') {
                // Tactical elbow crawl when prone
                const crawlL = isMoving ? s * 0.45 : 0;
                const crawlR = isMoving ? -s * 0.45 : 0;
                this._lerpBoneEuler(armL, -1.35 + crawlL, 0, 0.28, blend);
                this._lerpBoneEuler(foreL, -1.05, 0, 0, blend);
                this._lerpBoneEuler(armR, -1.35 + crawlR, 0, -0.28, blend);
                this._lerpBoneEuler(foreR, -1.05, 0, 0, blend);
            } else if (!this.isGrounded) {
                // Jump arms raised for balance
                this._lerpBoneEuler(armL, -0.65, 0, 0.28, blend);
                this._lerpBoneEuler(foreL, -0.85, 0, 0, blend);
                this._lerpBoneEuler(armR, -0.45, 0, -0.28, blend);
                this._lerpBoneEuler(foreR, -0.85, 0, 0, blend);
            } else if (isMoving) {
                // Athletic Opposite-to-Legs Arm Swing with Natural Bent Elbows!
                const armAmp = sprinting ? 0.92 : 0.56;
                const elbowBend = sprinting ? -1.28 : -0.58;
                // Left arm swings OPPOSITE to left leg (when legL is +s back, armL is -s forward)
                const swingL = -s * armAmp;
                const swingR = s * armAmp;
                const elbowL = elbowBend - Math.max(0, -swingL) * 0.35;
                const elbowR = elbowBend - Math.max(0, -swingR) * 0.35;

                this._lerpBoneEuler(armL, swingL, 0, 0.10, blend);
                this._lerpBoneEuler(foreL, elbowL, 0, 0, blend);
                this._lerpBoneEuler(armR, swingR, 0, -0.10, blend);
                this._lerpBoneEuler(foreR, elbowR, 0, 0, blend);
            } else {
                // Natural Relaxed Idle Arms at Sides (soft elbow bend, gentle breath sway)
                const breath = Math.sin(time * 2.2) * 0.035;
                this._lerpBoneEuler(armL, -0.06 + breath, 0, 0.09, blend * 0.8);
                this._lerpBoneEuler(foreL, -0.28 - breath, 0, 0, blend * 0.8);
                this._lerpBoneEuler(armR, -0.06 - breath, 0, -0.09, blend * 0.8);
                this._lerpBoneEuler(foreR, -0.28 + breath, 0, 0, blend * 0.8);
            }
        } else {
            // Armed Two-Handed Rifle / Pistol Poses
            const pitchAdj = -this.pitch * 0.45 + this.recoilPitch * 1.4;
            if (sprinting && isMoving && !isFiring && !isAiming && this.isGrounded) {
                // Tactical Across-Chest Sprint Rifle Carry with energetic sprint pump
                const pump = Math.sin(phase) * 0.14;
                this._lerpBoneEuler(armR, -0.82 + pump, 0.28, -0.12, blend);
                this._lerpBoneEuler(foreR, -1.18, 0.15, 0, blend);
                this._lerpBoneEuler(armL, -0.78 - pump, -0.45, 0.15, blend);
                this._lerpBoneEuler(foreL, -1.25, -0.25, 0, blend);
                updateWeaponVisuals(Math.abs(s) * 0.04, c * 0.035, true);
            } else {
                // Combat Aim / Hip-Fire / Low-Ready Two-Handed Grip
                const aimBoost = isAiming || isFiring ? -0.18 : 0.0;
                const walkBob = isMoving ? Math.sin(phase) * 0.06 : Math.sin(time * 2.2) * 0.02;
                this._lerpBoneEuler(armR, -1.08 + aimBoost + pitchAdj + walkBob, 0.12, -0.10, blend);
                this._lerpBoneEuler(foreR, -0.58 - this.adsWeight * 0.18, 0.10, 0, blend);
                this._lerpBoneEuler(armL, -1.02 + aimBoost + pitchAdj - walkBob * 0.5, -0.36, 0.12, blend);
                this._lerpBoneEuler(foreL, -0.88 - this.adsWeight * 0.12, -0.22, 0, blend);
                updateWeaponVisuals(isMoving ? Math.abs(s) * 0.022 : 0, isMoving ? c * 0.02 : 0, false);
            }
        }

        // 5b. PROCEDURAL RELOAD, GRENADE THROW & HIT FLINCH OVERLAYS (11-Joint Operative)
        if (this.grenadeAnimTimer > 0) {
            // Explosive overhead grenade throw arc
            const gProg = 1.0 - (this.grenadeAnimTimer / 0.55);
            const windup = gProg < 0.35 ? (gProg / 0.35) : (1.0 - (gProg - 0.35) / 0.65);
            torsoTwistY += (gProg < 0.35 ? -0.38 : 0.48);
            torsoLeanX += (gProg < 0.35 ? -0.14 : 0.22);
            this._lerpBoneEuler(armR, -2.35 + (gProg > 0.35 ? (gProg - 0.35) * 1.8 : 0), 0.18, -0.25, blend * 2.0);
            this._lerpBoneEuler(foreR, -0.85 * windup, 0, 0, blend * 2.0);
            this._lerpBoneEuler(armL, -0.75, -0.25, 0.25, blend * 1.6);
            this._lerpBoneEuler(foreL, -0.95, 0, 0, blend * 1.6);
        } else if (this.reloadAnimTimer > 0 && !isFistActive) {
            // Tactical magazine swap & bolt rack animation
            const rCycle = Math.sin((this.reloadAnimTimer / Math.max(0.4, this.reloadAnimDuration * 0.75)) * Math.PI * 2);
            torsoLeanX += 0.08;
            this._lerpBoneEuler(armR, -0.92, 0.18, -0.14, blend * 1.5);
            this._lerpBoneEuler(foreR, -0.78, 0.12, 0, blend * 1.5);
            this._lerpBoneEuler(armL, -0.72 + rCycle * 0.36, -0.48 + rCycle * 0.22, 0.18, blend * 1.8);
            this._lerpBoneEuler(foreL, -1.15 - Math.abs(rCycle) * 0.28, -0.25, 0, blend * 1.8);
            if (this.weaponMount) {
                this.weaponMount.rotation.z = 0.34;
                this.weaponMount.rotation.x += 0.18;
            }
        }

        if (this.hitAnimTimer > 0) {
            const flinch = (this.hitAnimTimer / 0.22);
            torsoLeanX -= flinch * 0.24;
            torsoRollZ += flinch * 0.14;
        }

        if (!this.isAlive) {
            // Dramatic tactical elimination collapse
            if (pelvis) pelvis.position.y = THREE.MathUtils.lerp(pelvis.position.y, 0.22, blend * 1.5);
            this._lerpBoneEuler(pelvis, 1.15, 0, 0, blend * 1.5);
            this._lerpBoneEuler(torso, 0.35, 0, 0, blend * 1.5);
            this._lerpBoneEuler(head, 0.25, 0.2, 0, blend * 1.5);
            this._lerpBoneEuler(armL, -0.45, 0, 0.65, blend * 1.5);
            this._lerpBoneEuler(armR, -0.45, 0, -0.65, blend * 1.5);
            this._lerpBoneEuler(legL, -0.35, 0, 0.15, blend * 1.5);
            this._lerpBoneEuler(calfL, 1.1, 0, 0, blend * 1.5);
            this._lerpBoneEuler(legR, -0.25, 0, -0.15, blend * 1.5);
            this._lerpBoneEuler(calfR, 0.9, 0, 0, blend * 1.5);
            return;
        }

        // Apply Torso & Head smooth rotations
        this._lerpBoneEuler(torso, torsoLeanX, torsoTwistY, torsoRollZ, blend);

        const headPitch = (this.posture === 'PRONE') ? -0.55 : ((this.posture === 'CROUCH') ? -0.18 : (sprinting ? -0.16 : 0));
        this._lerpBoneEuler(head, headPitch - this.pitch * 0.45, -torsoTwistY * 0.5, 0, blend);

        // Legacy procedural fallback support (if non-articulated fallback limbs ever exist)
        if (this.leftLeg && this.rightLeg) {
            const legAngle = (isMoving && this.isGrounded) ? s * (sprinting ? 0.78 : 0.52) : 0;
            this.leftLeg.rotation.x = legAngle;
            this.rightLeg.rotation.x = -legAngle;
        }
    }

    addCameraTrauma(amount) {
        this.cameraTrauma = Math.min(1.0, this.cameraTrauma + amount);
    }

    updateCamera(dt, isAiming, activeWeapon) {
        let targetDist = isAiming ? 2.0 : (this.isSkydiving ? 5.2 : (this.isSwimming ? 3.6 : 3.6));
        if (isAiming && activeWeapon && activeWeapon.hasScope) {
            targetDist = 1.0;
        }
        this.cameraDistance = THREE.MathUtils.lerp(this.cameraDistance, targetDist, dt * 10);

        // Trauma camera shake
        let shakeX = 0, shakeY = 0, shakeZ = 0;
        if (this.cameraTrauma > 0.001) {
            this.cameraTrauma = Math.max(0, this.cameraTrauma - dt * 2.2);
            const traumaSq = this.cameraTrauma * this.cameraTrauma;
            shakeX = (Math.random() - 0.5) * traumaSq * 0.45;
            shakeY = (Math.random() - 0.5) * traumaSq * 0.45;
            shakeZ = (Math.random() - 0.5) * traumaSq * 0.45;
        }

        if (!this._camScratch) {
            this._camScratch = {
                yAxis: new THREE.Vector3(0, 1, 0),
                shoulderVec: new THREE.Vector3(),
                lookTarget: new THREE.Vector3(),
                camForward: new THREE.Vector3(),
                toBot: new THREE.Vector3(),
                closestPt: new THREE.Vector3()
            };
        }
        const S = this._camScratch;

        const horizDist = Math.cos(this.pitch) * this.cameraDistance;
        const camY = this.position.y + this.cameraHeightOffset + Math.sin(this.pitch) * this.cameraDistance;

        const shoulderOffset = (this.isSkydiving || this.isSwimming ? 0 : 0.52 * (1.0 - this.adsWeight * 0.85));
        S.shoulderVec.set(shoulderOffset, 0, 0).applyAxisAngle(S.yAxis, this.rotationY);

        let camX = this.position.x + Math.sin(this.rotationY) * horizDist + S.shoulderVec.x;
        let camZ = this.position.z + Math.cos(this.rotationY) * horizDist + S.shoulderVec.z;
        let camYc = camY;

        // Camera collision: pull the boom in when a wall / ceiling is between the character and the camera
        if (this.map && typeof this.map.raycast === 'function' && !this.inPlane) {
            if (!S.pivot) { S.pivot = new THREE.Vector3(); S.boom = new THREE.Vector3(); }
            S.pivot.set(this.position.x + S.shoulderVec.x * 0.5, this.position.y + this.cameraHeightOffset, this.position.z + S.shoulderVec.z * 0.5);
            S.boom.set(camX - S.pivot.x, camYc - S.pivot.y, camZ - S.pivot.z);
            const boomLen = S.boom.length();
            if (boomLen > 0.05) {
                S.boom.multiplyScalar(1 / boomLen);
                const hit = this.map.raycast(S.pivot, S.boom, boomLen + 0.3, { allSolids: true });
                let allowed = boomLen;
                if (hit && hit.collider !== 'ground') allowed = Math.max(0.35, hit.dist - 0.3);
                // smooth: snap in fast, ease back out slowly
                if (this._boomLen === undefined) this._boomLen = allowed;
                this._boomLen = allowed < this._boomLen ? allowed : THREE.MathUtils.lerp(this._boomLen, allowed, Math.min(1, dt * 4));
                const L = Math.min(this._boomLen, boomLen);
                camX = S.pivot.x + S.boom.x * L;
                camYc = S.pivot.y + S.boom.y * L;
                camZ = S.pivot.z + S.boom.z * L;
                // hide own character when the camera is jammed against it
                if (this.blenderModel) this.blenderModel.visible = L > 0.6 || this.isSkydiving;
            }
        }

        this.camera.position.set(camX + shakeX, Math.max(0.3, camYc + shakeY), camZ + shakeZ);

        // Field of view: ADS punch-in and real sniper scope zoom
        let targetFov = 65;
        if (isAiming) targetFov = (activeWeapon && activeWeapon.hasScope) ? (activeWeapon.scopeZoomFov || 20) * 1.4 : 52;
        else if (this.isSprinting && Math.hypot(this.velocity.x, this.velocity.z) > 9) targetFov = 70;
        if (Math.abs(this.camera.fov - targetFov) > 0.05) {
            this.camera.fov = THREE.MathUtils.lerp(this.camera.fov, targetFov, Math.min(1, dt * 12));
            this.camera.updateProjectionMatrix();
        }

        const targetDistAhead = 25.0;
        S.lookTarget.set(
            this.position.x - Math.sin(this.rotationY) * targetDistAhead + S.shoulderVec.x * 0.35,
            this.position.y + this.cameraHeightOffset - Math.tan(this.pitch) * targetDistAhead,
            this.position.z - Math.cos(this.rotationY) * targetDistAhead + S.shoulderVec.z * 0.35
        );
        this.camera.lookAt(S.lookTarget);

        // Fast Aim-Raycast for Dynamic Tactical Crosshair (Turns RED when hovering over enemy bot!)
        if (window.gameEngine && window.gameEngine.botManager && window.hud) {
            let targetLocked = false;
            this.camera.getWorldDirection(S.camForward);
            const origin = this.camera.position;
            const maxLockDist = (activeWeapon && activeWeapon.range) ? Math.min(120, activeWeapon.range) : 45;
            const eng = window.gameEngine;
            this._lockAccum = (this._lockAccum || 0) + dt;
            if (this._lockAccum > 0.08 && typeof eng._rayCapsule === 'function') {
                this._lockAccum = 0;
                let best = maxLockDist;
                for (const bot of eng.botManager.bots) {
                    if (!bot.isAlive || bot.inPlane || bot.isSkydiving) continue;
                    const h = eng._rayCapsule(origin, S.camForward, bot.position, 0.55, best);
                    if (h && h.t > 1.0) { best = h.t; targetLocked = true; }
                }
                if (targetLocked && this.map && typeof this.map.raycast === 'function') {
                    const wall = this.map.raycast(origin, S.camForward, best);
                    if (wall && wall.dist < best - 0.2) targetLocked = false;
                }
                this._lastLock = targetLocked;
            } else {
                targetLocked = !!this._lastLock;
            }
            const isMoving = Math.hypot(this.velocity.x, this.velocity.z) > 0.5;
            const isFiring = (performance.now() * 0.001 - (window.inventory ? window.inventory.lastFireTime : 0)) < 0.15;
            const isCrouch = (this.posture === 'CROUCH');
            window.hud.setCrosshairState(isMoving, isFiring, isCrouch, targetLocked);
        }
    }
}

window.PlayerController = PlayerController;
