// War Land 3D - Weapons, Ballistics, Grenade Physics & Loot System

const WEAPON_TYPES = {
    FISTS: {
        id: 'FISTS',
        name: 'Bare Fists',
        slot: 0,
        damage: 25,
        headshotMultiplier: 1.5,
        fireRate: 0.35,
        magSize: 0,
        maxReserveAmmo: 0,
        reloadTime: 0,
        range: 2.2,
        spread: 0,
        colorHex: 0xF59E0B,
        sound: 'playPunch',
        isMelee: true
    },
    AK47: {
        id: 'AK47',
        name: 'Dragon AK-47',
        slot: 1,
        damage: 34,
        headshotMultiplier: 2.0,
        fireRate: 0.11, // seconds per round
        magSize: 30,
        maxReserveAmmo: 180,
        reloadTime: 2.0,
        range: 150,
        spread: 0.024,
        colorHex: 0xEA580C,
        sound: 'playRifleShot',
        isPrimary: true
    },
    AWM: {
        id: 'AWM',
        name: 'Golden AWM Sniper',
        slot: 2,
        damage: 155,
        headshotMultiplier: 2.5,
        fireRate: 1.2,
        magSize: 5,
        maxReserveAmmo: 30,
        reloadTime: 2.8,
        range: 400,
        spread: 0.002,
        colorHex: 0xF59E0B,
        sound: 'playSniperShot',
        hasScope: true,
        scopeZoomFov: 20,
        isPrimary: true
    },
    SPAS12: {
        id: 'SPAS12',
        name: 'Cyber Shotgun',
        slot: 1,
        damage: 20, // per pellet (8 pellets)
        pellets: 8,
        headshotMultiplier: 1.5,
        fireRate: 0.65,
        magSize: 8,
        maxReserveAmmo: 48,
        reloadTime: 2.3,
        range: 45,
        spread: 0.085,
        colorHex: 0x3B82F6,
        sound: 'playShotgunShot',
        isPrimary: true
    },
    DEAGLE: {
        id: 'DEAGLE',
        name: 'Desert Eagle',
        slot: 3,
        damage: 54,
        headshotMultiplier: 2.0,
        fireRate: 0.28,
        magSize: 7,
        maxReserveAmmo: 42,
        reloadTime: 1.5,
        range: 80,
        spread: 0.035,
        colorHex: 0x94A3B8,
        sound: 'playPistolShot',
        isSecondary: true
    }
};

class WeaponInventory {
    constructor() {
        // Slot 0: Fists (always equipped)
        // Slot 1: Primary Weapon 1 (starts empty)
        // Slot 2: Primary Weapon 2 (starts empty)
        // Slot 3: Pistol / Secondary (starts empty)
        this.weapons = {
            0: { ...WEAPON_TYPES.FISTS, damage: this.getPunchDamage() },
            1: null,
            2: null,
            3: null
        };
        this.activeSlot = 0; // Starts with fists! Empty hands at match start
        this.grenadeCount = 3;
        this.medkitCount = 2;
        this.isReloading = false;
        this.reloadTimer = 0;
        this.lastFireTime = 0;
        this.isAiming = false;
    }

    getPunchDamage() {
        const pLevel = localStorage.getItem('warland_punch_power') || 'default';
        if (pLevel === 'god_fist') return 75;
        if (pLevel === 'cyber_knuckle') return 50;
        if (pLevel === 'iron_fist') return 35;
        return 25;
    }

    getActiveWeapon() {
        return this.weapons[this.activeSlot] || this.weapons[0];
    }

    constructor_backpack_init() {}

    _ensureBackpackProps() {
        if (typeof this.extraAmmo !== 'number') this.extraAmmo = 60;
        if (typeof this.armorPlates !== 'number') this.armorPlates = 1;
        if (typeof this.backpackCapacity !== 'number') this.backpackCapacity = 24;
    }

    switchSlot(slot) {
        if (slot === 0 || this.weapons[slot]) {
            this.activeSlot = slot;
            this.isReloading = false;
            this.isAiming = false;
            if (window.player) window.player.updateHolsteredWeapons();
            if (window.hud) window.hud.updateWeaponUi();
        }
    }

    dropWeaponSlot(slot) {
        if (slot < 1 || slot > 3 || !this.weapons[slot]) return null;
        const w = this.weapons[slot];
        const droppedType = `GUN_${w.id}`;
        this.weapons[slot] = null;
        if (this.activeSlot === slot) {
            this.isReloading = false;
            this.isAiming = false;
            if (this.weapons[1]) this.activeSlot = 1;
            else if (this.weapons[2]) this.activeSlot = 2;
            else if (this.weapons[3]) this.activeSlot = 3;
            else this.activeSlot = 0;
        }
        if (window.player) window.player.updateHolsteredWeapons();
        if (window.hud) window.hud.updateWeaponUi();
        return droppedType;
    }

    addUniversalAmmo(rounds = 30) {
        this._ensureBackpackProps();
        this.extraAmmo = Math.min(360, this.extraAmmo + rounds);
        const w = this.getActiveWeapon();
        if (w && !w.isMelee) {
            w.reserveAmmo = Math.min(w.maxReserveAmmo, w.reserveAmmo + rounds);
        } else {
            // Also top up first equipped firearm if currently holding fists
            for (const s of [1, 2, 3]) {
                if (this.weapons[s]) {
                    this.weapons[s].reserveAmmo = Math.min(this.weapons[s].maxReserveAmmo, this.weapons[s].reserveAmmo + rounds);
                    break;
                }
            }
        }
    }

    getBackpackItems() {
        this._ensureBackpackProps();
        const items = [];
        const glooCount = (window.gameEngine && typeof window.gameEngine.playerGlooWallCount === 'number')
            ? window.gameEngine.playerGlooWallCount : 0;

        for (const s of [1, 2, 3]) {
            const w = this.weapons[s];
            if (w) {
                items.push({
                    key: `slot_${s}`,
                    slot: s,
                    type: `GUN_${w.id}`,
                    label: `${w.name}`,
                    sublabel: `Slot ${s} • ${w.ammoInMag}/${w.reserveAmmo}`,
                    icon: w.id === 'AWM' ? '🎯' : (w.id === 'SPAS12' ? '💥' : (w.id === 'DEAGLE' ? '🔫' : '🔥')),
                    qty: 1,
                    weight: 3,
                    rarity: w.id === 'AWM' ? 'legendary' : (w.id === 'AK47' ? 'epic' : 'rare'),
                    isEquipped: this.activeSlot === s,
                    canEquip: this.activeSlot !== s,
                    canUse: false,
                    canDrop: true
                });
            }
        }

        const totalAmmo = this.extraAmmo;
        if (totalAmmo > 0) {
            items.push({
                key: 'AMMO',
                type: 'AMMO',
                label: 'Tactical Ammo',
                sublabel: `${totalAmmo} Rounds`,
                icon: '🟡',
                qty: totalAmmo,
                dropStep: Math.min(30, totalAmmo),
                weight: Math.max(1, Math.ceil(totalAmmo / 40)),
                rarity: 'common',
                canEquip: false,
                canUse: false,
                canDrop: true
            });
        }
        if (this.grenadeCount > 0) {
            items.push({
                key: 'GRENADE',
                type: 'GRENADE',
                label: 'Frag Grenade',
                sublabel: `Explosive ×${this.grenadeCount}`,
                icon: '💣',
                qty: this.grenadeCount,
                dropStep: 1,
                weight: this.grenadeCount,
                rarity: 'rare',
                canEquip: false,
                canUse: true,
                canDrop: true
            });
        }
        if (this.medkitCount > 0) {
            items.push({
                key: 'MEDKIT',
                type: 'MEDKIT',
                label: 'Field Medkit',
                sublabel: `+75 HP ×${this.medkitCount}`,
                icon: '🩹',
                qty: this.medkitCount,
                dropStep: 1,
                weight: this.medkitCount,
                rarity: 'rare',
                canEquip: false,
                canUse: true,
                canDrop: true
            });
        }
        if (glooCount > 0) {
            items.push({
                key: 'GLOO_WALL',
                type: 'GLOO_WALL',
                label: 'Gloo Wall',
                sublabel: `Cover Shield ×${glooCount}`,
                icon: '🧊',
                qty: glooCount,
                dropStep: 1,
                weight: glooCount,
                rarity: 'epic',
                canEquip: false,
                canUse: true,
                canDrop: true
            });
        }
        if (this.armorPlates > 0) {
            items.push({
                key: 'ARMOR',
                type: 'ARMOR',
                label: 'Kevlar Vest',
                sublabel: `Full Armor ×${this.armorPlates}`,
                icon: '🦺',
                qty: this.armorPlates,
                dropStep: 1,
                weight: this.armorPlates * 2,
                rarity: 'epic',
                canEquip: false,
                canUse: true,
                canDrop: true
            });
        }
        return items;
    }

    getBackpackUsage() {
        this._ensureBackpackProps();
        const items = this.getBackpackItems();
        let used = 0;
        let count = 0;
        for (const it of items) {
            used += (it.weight || 1);
            count += (it.key === 'AMMO') ? Math.ceil(it.qty / 30) : it.qty;
        }
        return { used, capacity: this.backpackCapacity, count };
    }

    pickupWeapon(itemType) {
        let typeDef = null;
        if (itemType === 'GUN_AK47' || itemType === 'AK47') typeDef = WEAPON_TYPES.AK47;
        else if (itemType === 'GUN_AWM' || itemType === 'AWM') typeDef = WEAPON_TYPES.AWM;
        else if (itemType === 'GUN_SPAS12' || itemType === 'SPAS12') typeDef = WEAPON_TYPES.SPAS12;
        else if (itemType === 'GUN_DEAGLE' || itemType === 'DEAGLE') typeDef = WEAPON_TYPES.DEAGLE;

        if (!typeDef) return false;

        if (typeDef.isSecondary) {
            // Pistol goes to Slot 3
            if (this.weapons[3] && this.weapons[3].id === typeDef.id) {
                this.weapons[3].reserveAmmo = Math.min(this.weapons[3].maxReserveAmmo, this.weapons[3].reserveAmmo + typeDef.magSize * 2);
            } else {
                this.weapons[3] = { ...typeDef, ammoInMag: typeDef.magSize, reserveAmmo: typeDef.magSize * 3 };
            }
            if (this.activeSlot === 0) {
                this.activeSlot = 3;
            }
        } else {
            // Primary weapon (Slots 1 & 2)
            if (!this.weapons[1]) {
                this.weapons[1] = { ...typeDef, ammoInMag: typeDef.magSize, reserveAmmo: typeDef.magSize * 3 };
                if (this.activeSlot === 0) this.activeSlot = 1;
            } else if (!this.weapons[2]) {
                this.weapons[2] = { ...typeDef, ammoInMag: typeDef.magSize, reserveAmmo: typeDef.magSize * 3 };
                if (this.activeSlot === 0) this.activeSlot = 2;
            } else {
                // If already carrying this weapon, add ammo
                if (this.weapons[1].id === typeDef.id) {
                    this.weapons[1].reserveAmmo = Math.min(this.weapons[1].maxReserveAmmo, this.weapons[1].reserveAmmo + typeDef.magSize * 2);
                } else if (this.weapons[2].id === typeDef.id) {
                    this.weapons[2].reserveAmmo = Math.min(this.weapons[2].maxReserveAmmo, this.weapons[2].reserveAmmo + typeDef.magSize * 2);
                } else {
                    // Replace active slot if 1 or 2, else replace slot 1
                    const targetSlot = (this.activeSlot === 2) ? 2 : 1;
                    this.weapons[targetSlot] = { ...typeDef, ammoInMag: typeDef.magSize, reserveAmmo: typeDef.magSize * 3 };
                    this.activeSlot = targetSlot;
                }
            }
        }

        if (window.player) window.player.updateHolsteredWeapons();
        if (window.hud) window.hud.updateWeaponUi();
        return true;
    }

    startReload() {
        const weapon = this.getActiveWeapon();
        if (!weapon || weapon.isMelee) return false;
        this._ensureBackpackProps();
        if (this.isReloading || weapon.ammoInMag >= weapon.magSize || (weapon.reserveAmmo <= 0 && this.extraAmmo <= 0)) {
            return false;
        }
        this.isReloading = true;
        this.reloadTimer = weapon.reloadTime;
        if (window.soundEngine) window.soundEngine.playReload();
        if (window.player && typeof window.player.onReloadStarted === 'function') {
            window.player.onReloadStarted(weapon.reloadTime);
        }
        return true;
    }

    update(dt) {
        if (this.isReloading) {
            this.reloadTimer -= dt;
            if (this.reloadTimer <= 0) {
                const weapon = this.getActiveWeapon();
                if (weapon && !weapon.isMelee) {
                    this._ensureBackpackProps();
                    const needed = weapon.magSize - weapon.ammoInMag;
                    let toAdd = Math.min(needed, weapon.reserveAmmo);
                    weapon.ammoInMag += toAdd;
                    weapon.reserveAmmo -= toAdd;
                    if (weapon.ammoInMag < weapon.magSize && this.extraAmmo > 0) {
                        const extraNeed = weapon.magSize - weapon.ammoInMag;
                        const pull = Math.min(extraNeed, this.extraAmmo);
                        weapon.ammoInMag += pull;
                        this.extraAmmo -= pull;
                    }
                }
                this.isReloading = false;
                if (window.hud) window.hud.updateWeaponUi();
            }
        }
    }
}

// Active Grenade in flight
class ActiveGrenade {
    constructor(scene, startPos, velocity) {
        this.scene = scene;
        this.position = startPos.clone();
        this.velocity = velocity.clone();
        this.fuseTimer = 2.8;
        this.exploded = false;

        // Visual 3D Grenade Mesh
        const geom = new THREE.DodecahedronGeometry(0.25, 1);
        const mat = new THREE.MeshLambertMaterial({ color: 0x166534, wireframe: false });
        this.mesh = new THREE.Mesh(geom, mat);
        this.mesh.position.copy(this.position);
        this.mesh.castShadow = true;
        this.scene.add(this.mesh);
    }

    update(dt, colliders, onExplode) {
        if (this.exploded) return;
        this.fuseTimer -= dt;
        const map = window.gameEngine && window.gameEngine.map;

        // Sub-stepped ballistic flight with wall / floor / roof bounces
        const steps = Math.max(1, Math.ceil(this.velocity.length() * dt / 0.3));
        const h = dt / steps;
        const R = 0.2;
        if (!this._dir) { this._dir = new THREE.Vector3(); this._prev = new THREE.Vector3(); }
        for (let i = 0; i < steps; i++) {
            this.velocity.y -= 19.6 * h;
            this._prev.copy(this.position);
            const len = this.velocity.length() * h;
            if (map && typeof map.raycast === 'function' && len > 1e-5) {
                this._dir.copy(this.velocity).normalize();
                const hit = map.raycast(this._prev, this._dir, len + R, { allSolids: true });
                if (hit && hit.collider !== 'ground') {
                    // Determine the hit face normal from where we hit the box
                    const p = hit.point;
                    const c = hit.collider;
                    let nx = 0, ny = 0, nz = 0;
                    if (c.min && c.max && !c.obb) {
                        const dxl = Math.abs(p.x - c.min.x), dxr = Math.abs(p.x - c.max.x);
                        const dyb = Math.abs(p.y - c.min.y), dyt = Math.abs(p.y - c.max.y);
                        const dzb = Math.abs(p.z - c.min.z), dzf = Math.abs(p.z - c.max.z);
                        const m = Math.min(dxl, dxr, dyb, dyt, dzb, dzf);
                        if (m === dxl) nx = -1; else if (m === dxr) nx = 1;
                        else if (m === dyb) ny = -1; else if (m === dyt) ny = 1;
                        else if (m === dzb) nz = -1; else nz = 1;
                    } else if (c.obb) {
                        nx = -this._dir.x; nz = -this._dir.z;
                        const l = Math.hypot(nx, nz) || 1; nx /= l; nz /= l;
                    } else { // cylinder rock
                        nx = p.x - c.x; nz = p.z - c.z;
                        const l = Math.hypot(nx, nz) || 1; nx /= l; nz /= l;
                    }
                    const vn = this.velocity.x * nx + this.velocity.y * ny + this.velocity.z * nz;
                    if (vn < 0) {
                        this.velocity.x -= 1.55 * vn * nx;
                        this.velocity.y -= 1.55 * vn * ny;
                        this.velocity.z -= 1.55 * vn * nz;
                        this.velocity.multiplyScalar(0.7);
                        if (window.soundEngine && typeof window.soundEngine.playGrenadeBounce === 'function' && Math.abs(vn) > 3) {
                            try { window.soundEngine.playGrenadeBounce(); } catch (_) {}
                        }
                    }
                    this.position.copy(p).addScaledVector(this._dir, -R * 0.6);
                    continue;
                }
            }
            this.position.addScaledVector(this.velocity, h);
            // Floors, roofs, ramps and terrain
            const g = map && typeof map.probeGround === 'function'
                ? map.probeGround(this.position.x, this.position.z, this._prev.y, 0.05)
                : 0;
            if (this.position.y - R <= g && this.velocity.y < 0) {
                this.position.y = g + R;
                this.velocity.y = Math.abs(this.velocity.y) > 2.0 ? -this.velocity.y * 0.38 : 0;
                this.velocity.x *= 0.72;
                this.velocity.z *= 0.72;
            }
        }

        this.mesh.position.copy(this.position);
        this.mesh.rotation.x += this.velocity.z * dt * 2;
        this.mesh.rotation.z -= this.velocity.x * dt * 2;

        if (this.fuseTimer <= 0) {
            this.explode(onExplode);
        }
    }

    explode(onExplode) {
        this.exploded = true;
        this.scene.remove(this.mesh);
        if (window.soundEngine) window.soundEngine.playExplosion();

        // Spawn visual explosion fireball particles
        if (window.gameEngine) {
            window.gameEngine.spawnExplosionEffect(this.position);
        }
        if (onExplode) {
            onExplode(this.position, 12, 180);
        }
    }
}

// =========================================================================
// CUSTOM GLOO WALL SKINS & PROCEDURAL CANVAS TEXTURE ENGINE
// =========================================================================
const GLOO_WALL_SKINS = [
    {
        id: 'gloo_classic',
        name: 'Frost Crystal',
        subtitle: 'Cryo Ice Barrier',
        price: 0,
        badge: 'FREE',
        pattern: 'frost',
        baseHex: '#0ea5e9',
        accentHex: '#bae6fd',
        trimHex: '#38bdf8',
        emissiveHex: '#0284c7',
        emissiveIntensity: 0.28,
        roughness: 0.22,
        metalness: 0.22,
        opacity: 0.88,
        swatchGradient: 'linear-gradient(135deg, #0284c7, #38bdf8, #bae6fd)'
    },
    {
        id: 'gloo_cyber',
        name: 'Cyber Neon',
        subtitle: 'Electric Circuit Matrix',
        price: 150,
        badge: 'RARE',
        pattern: 'cyber',
        baseHex: '#0f172a',
        accentHex: '#06b6d4',
        trimHex: '#22d3ee',
        emissiveHex: '#06b6d4',
        emissiveIntensity: 0.45,
        roughness: 0.26,
        metalness: 0.65,
        opacity: 0.94,
        swatchGradient: 'linear-gradient(135deg, #0f172a, #0891b2, #22d3ee)'
    },
    {
        id: 'gloo_magma',
        name: 'Magma Forge',
        subtitle: 'Volcanic Obsidian Core',
        price: 220,
        badge: 'EPIC',
        pattern: 'magma',
        baseHex: '#1c1917',
        accentHex: '#f97316',
        trimHex: '#facc15',
        emissiveHex: '#ea580c',
        emissiveIntensity: 0.55,
        roughness: 0.48,
        metalness: 0.35,
        opacity: 0.97,
        swatchGradient: 'linear-gradient(135deg, #1c1917, #ea580c, #facc15)'
    },
    {
        id: 'gloo_emerald',
        name: 'Emerald Hex',
        subtitle: 'Tactical Bio-Armor',
        price: 260,
        badge: 'EPIC',
        pattern: 'hex',
        baseHex: '#064e3b',
        accentHex: '#10b981',
        trimHex: '#6ee7b7',
        emissiveHex: '#059669',
        emissiveIntensity: 0.38,
        roughness: 0.28,
        metalness: 0.48,
        opacity: 0.92,
        swatchGradient: 'linear-gradient(135deg, #064e3b, #10b981, #6ee7b7)'
    },
    {
        id: 'gloo_royal',
        name: 'Royal Gold',
        subtitle: 'Imperial Crown Aegis',
        price: 300,
        badge: 'LEGEND',
        pattern: 'royal',
        baseHex: '#1e1b4b',
        accentHex: '#f59e0b',
        trimHex: '#fde68a',
        emissiveHex: '#b45309',
        emissiveIntensity: 0.36,
        roughness: 0.20,
        metalness: 0.78,
        opacity: 0.96,
        swatchGradient: 'linear-gradient(135deg, #1e1b4b, #d97706, #fde68a)'
    },
    {
        id: 'gloo_crimson',
        name: 'Blood Dragon',
        subtitle: 'Shadow Scale Fortress',
        price: 350,
        badge: 'MYTHIC',
        pattern: 'dragon',
        baseHex: '#18181b',
        accentHex: '#e11d48',
        trimHex: '#fb7185',
        emissiveHex: '#be123c',
        emissiveIntensity: 0.52,
        roughness: 0.28,
        metalness: 0.62,
        opacity: 0.96,
        swatchGradient: 'linear-gradient(135deg, #18181b, #be123c, #fb7185)'
    }
];

const GlooWallSkinManager = {
    STORAGE_OWNED: 'warland_gloo_owned_v1',
    STORAGE_EQUIPPED: 'warland_gloo_equipped_v1',
    textureCache: {},

    getOwnedIds() {
        try {
            const raw = localStorage.getItem(this.STORAGE_OWNED);
            const parsed = raw ? JSON.parse(raw) : ['gloo_classic'];
            if (!Array.isArray(parsed) || !parsed.includes('gloo_classic')) return ['gloo_classic'];
            return parsed;
        } catch (e) {
            return ['gloo_classic'];
        }
    },

    isOwned(id) {
        return this.getOwnedIds().includes(id);
    },

    unlock(id) {
        const owned = this.getOwnedIds();
        if (!owned.includes(id)) {
            owned.push(id);
            try { localStorage.setItem(this.STORAGE_OWNED, JSON.stringify(owned)); } catch (e) {}
        }
    },

    getEquippedId() {
        try {
            const saved = localStorage.getItem(this.STORAGE_EQUIPPED);
            if (saved && GLOO_WALL_SKINS.some(s => s.id === saved) && this.isOwned(saved)) {
                return saved;
            }
        } catch (e) {}
        return 'gloo_classic';
    },

    equip(id) {
        if (!this.isOwned(id)) return false;
        try { localStorage.setItem(this.STORAGE_EQUIPPED, id); } catch (e) {}
        return true;
    },

    getSkinById(id) {
        return GLOO_WALL_SKINS.find(s => s.id === id) || GLOO_WALL_SKINS[0];
    },

    getEquippedSkin() {
        return this.getSkinById(this.getEquippedId());
    },

    getTexture(skinId) {
        const skin = this.getSkinById(skinId);
        if (this.textureCache[skin.id]) return this.textureCache[skin.id];

        const canvas = document.createElement('canvas');
        canvas.width = 512;
        canvas.height = 256;
        const ctx = canvas.getContext('2d');

        const bgGrad = ctx.createLinearGradient(0, 0, 512, 256);
        bgGrad.addColorStop(0, skin.baseHex);
        bgGrad.addColorStop(0.5, skin.emissiveHex);
        bgGrad.addColorStop(1, skin.baseHex);
        ctx.fillStyle = bgGrad;
        ctx.fillRect(0, 0, 512, 256);

        ctx.save();
        if (skin.pattern === 'frost') {
            for (let i = 0; i < 28; i++) {
                const x = (i * 47) % 512;
                const y = (i * 83) % 256;
                ctx.fillStyle = i % 2 === 0 ? 'rgba(255,255,255,0.16)' : 'rgba(186,230,253,0.12)';
                ctx.beginPath();
                ctx.moveTo(x, y - 34);
                ctx.lineTo(x + 28, y);
                ctx.lineTo(x, y + 34);
                ctx.lineTo(x - 28, y);
                ctx.closePath();
                ctx.fill();
            }
            ctx.strokeStyle = 'rgba(224,242,254,0.45)';
            ctx.lineWidth = 2;
            for (let x = 0; x < 512; x += 64) {
                ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x + 32, 128); ctx.lineTo(x, 256); ctx.stroke();
            }
        } else if (skin.pattern === 'cyber') {
            ctx.strokeStyle = 'rgba(34,211,238,0.55)';
            ctx.lineWidth = 2.5;
            for (let x = 24; x < 512; x += 48) {
                ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, 256); ctx.stroke();
            }
            for (let y = 24; y < 256; y += 48) {
                ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(512, y); ctx.stroke();
            }
            ctx.strokeStyle = '#67e8f9';
            ctx.lineWidth = 4;
            for (let i = 0; i < 8; i++) {
                const sx = 32 + i * 60;
                ctx.beginPath();
                ctx.moveTo(sx, 20);
                ctx.lineTo(sx, 96);
                ctx.lineTo(sx + 28, 124);
                ctx.lineTo(sx + 28, 226);
                ctx.stroke();
                ctx.fillStyle = '#a5f3fc';
                ctx.beginPath(); ctx.arc(sx + 28, 124, 5, 0, Math.PI * 2); ctx.fill();
            }
        } else if (skin.pattern === 'magma') {
            ctx.fillStyle = '#1c1917';
            ctx.fillRect(0, 0, 512, 256);
            ctx.strokeStyle = '#f97316';
            ctx.lineWidth = 7;
            ctx.shadowColor = '#facc15';
            ctx.shadowBlur = 14;
            const cracks = [
                [[0, 40], [95, 78], [180, 42], [290, 120], [410, 88], [512, 130]],
                [[0, 175], [110, 135], [210, 195], [330, 152], [440, 210], [512, 180]],
                [[140, 0], [180, 110], [150, 256]],
                [[340, 0], [310, 125], [365, 256]]
            ];
            cracks.forEach(pts => {
                ctx.beginPath();
                pts.forEach((p, idx) => idx === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1]));
                ctx.stroke();
            });
            ctx.strokeStyle = '#fef08a';
            ctx.lineWidth = 2.5;
            cracks.forEach(pts => {
                ctx.beginPath();
                pts.forEach((p, idx) => idx === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1]));
                ctx.stroke();
            });
        } else if (skin.pattern === 'hex') {
            const r = 24;
            const dx = r * 1.5;
            const dy = r * Math.sqrt(3);
            ctx.strokeStyle = 'rgba(110,231,183,0.72)';
            ctx.lineWidth = 2.4;
            for (let row = -1; row < 10; row++) {
                for (let col = -1; col < 16; col++) {
                    const cx = col * dx;
                    const cy = row * dy + (col % 2 ? dy * 0.5 : 0);
                    ctx.beginPath();
                    for (let a = 0; a < 6; a++) {
                        const ang = (Math.PI / 3) * a;
                        const px = cx + (r - 2) * Math.cos(ang);
                        const py = cy + (r - 2) * Math.sin(ang);
                        if (a === 0) ctx.moveTo(px, py); else ctx.lineTo(px, py);
                    }
                    ctx.closePath();
                    if ((row + col) % 3 === 0) {
                        ctx.fillStyle = 'rgba(16,185,129,0.30)';
                        ctx.fill();
                    }
                    ctx.stroke();
                }
            }
        } else if (skin.pattern === 'royal') {
            ctx.strokeStyle = '#f59e0b';
            ctx.lineWidth = 3;
            for (let x = -128; x < 640; x += 64) {
                ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x + 256, 256); ctx.stroke();
                ctx.beginPath(); ctx.moveTo(x + 256, 0); ctx.lineTo(x, 256); ctx.stroke();
            }
            ctx.fillStyle = 'rgba(245,158,11,0.34)';
            ctx.strokeStyle = '#fde68a';
            ctx.lineWidth = 5;
            ctx.beginPath();
            ctx.moveTo(256, 46);
            ctx.lineTo(318, 76);
            ctx.lineTo(304, 170);
            ctx.lineTo(256, 214);
            ctx.lineTo(208, 170);
            ctx.lineTo(194, 76);
            ctx.closePath();
            ctx.fill();
            ctx.stroke();
        } else if (skin.pattern === 'dragon') {
            ctx.fillStyle = '#18181b';
            ctx.fillRect(0, 0, 512, 256);
            ctx.strokeStyle = '#f43f5e';
            ctx.lineWidth = 4;
            for (let y = 18; y < 256; y += 34) {
                for (let x = 0; x < 512; x += 48) {
                    const ox = (Math.floor(y / 34) % 2) * 24;
                    ctx.beginPath();
                    ctx.arc(x + ox, y, 22, 0.15 * Math.PI, 0.85 * Math.PI);
                    ctx.stroke();
                }
            }
            ctx.strokeStyle = '#fda4af';
            ctx.lineWidth = 6;
            ctx.beginPath();
            ctx.moveTo(186, 42); ctx.lineTo(256, 118); ctx.lineTo(326, 42);
            ctx.moveTo(198, 116); ctx.lineTo(256, 184); ctx.lineTo(314, 116);
            ctx.stroke();
        }
        ctx.restore();

        ctx.fillStyle = skin.trimHex;
        ctx.fillRect(0, 0, 512, 14);
        ctx.fillRect(0, 242, 512, 14);
        ctx.strokeStyle = 'rgba(255,255,255,0.45)';
        ctx.lineWidth = 2;
        ctx.strokeRect(4, 18, 504, 220);

        const tex = new THREE.CanvasTexture(canvas);
        tex.wrapS = THREE.RepeatWrapping;
        tex.wrapT = THREE.ClampToEdgeWrapping;
        tex.needsUpdate = true;
        this.textureCache[skin.id] = tex;
        return tex;
    },

    applySkinToMesh(meshRoot, skinId) {
        const skin = this.getSkinById(skinId);
        const tex = this.getTexture(skin.id);
        meshRoot.traverse((child) => {
            if (child.isMesh) {
                child.material = new THREE.MeshStandardMaterial({
                    map: tex,
                    color: 0xffffff,
                    emissive: new THREE.Color(skin.emissiveHex),
                    emissiveIntensity: skin.emissiveIntensity,
                    roughness: skin.roughness,
                    metalness: skin.metalness,
                    transparent: skin.opacity < 0.99,
                    opacity: skin.opacity,
                    side: THREE.DoubleSide
                });
            }
        });
    }
};

window.GLOO_WALL_SKINS = GLOO_WALL_SKINS;
window.GlooWallSkinManager = GlooWallSkinManager;

// Free Fire Deployable Gloo Wall Shield (with Custom Equipped Skin Textures)
class GlooWallInstance {
    constructor(scene, pos, rotY, skinId = null) {
        this.scene = scene;
        this.position = pos.clone();
        this.rotY = rotY;
        this.hp = 350;
        this.maxHp = 350;
        this.lifetime = 30.0;
        this.isDestroyed = false;
        this.skinId = skinId || GlooWallSkinManager.getEquippedId();
        this.skin = GlooWallSkinManager.getSkinById(this.skinId);

        let mesh = null;
        if (window.blenderAssetLoader && window.blenderAssetLoader.models['gloowall']) {
            mesh = window.blenderAssetLoader.createGlooWallInstance(pos.x, pos.y, pos.z, rotY);
            if (mesh) {
                GlooWallSkinManager.applySkinToMesh(mesh, this.skinId);
            }
        }

        if (!mesh) {
            const tex = GlooWallSkinManager.getTexture(this.skinId);
            const geom = new THREE.CylinderGeometry(3.0, 3.0, 2.6, 18, 1, false, -Math.PI * 0.35, Math.PI * 0.7);
            const mat = new THREE.MeshStandardMaterial({
                map: tex,
                color: 0xffffff,
                emissive: new THREE.Color(this.skin.emissiveHex),
                emissiveIntensity: this.skin.emissiveIntensity,
                roughness: this.skin.roughness,
                metalness: this.skin.metalness,
                transparent: this.skin.opacity < 0.99,
                opacity: this.skin.opacity,
                side: THREE.DoubleSide
            });
            mesh = new THREE.Mesh(geom, mat);
            mesh.position.set(pos.x, pos.y + 1.3, pos.z);
            mesh.rotation.y = rotY;
            mesh.castShadow = true;
            mesh.receiveShadow = true;
        }

        this.mesh = mesh;
        this.scene.add(this.mesh);

        // Register a solid ORIENTED collider (matches the wall's facing; blocks movement, bullets & grenades)
        const map = window.gameEngine && window.gameEngine.map;
        if (map && typeof map.addDynamicBoxCollider === 'function') {
            this.collider = map.addDynamicBoxCollider(pos, 2.5, 0.45, pos.y, pos.y + 2.7, rotY, { gloo: this });
        } else {
            this.collider = {
                min: new THREE.Vector3(pos.x - 2.4, pos.y, pos.z - 1.2),
                max: new THREE.Vector3(pos.x + 2.4, pos.y + 2.8, pos.z + 1.2),
                isStairs: false,
                topY: pos.y + 2.8,
                gloo: this
            };
            if (map) map.colliders.push(this.collider);
        }
    }

    takeDamage(dmg) {
        this.hp -= dmg;
        if (this.mesh) {
            this.mesh.traverse(child => {
                if (child.isMesh && child.material && child.material.emissive) {
                    const prevIntensity = child.material.emissiveIntensity;
                    child.material.emissiveIntensity = 1.0;
                    setTimeout(() => {
                        if (!this.isDestroyed && child.material && child.material.emissive) {
                            child.material.emissiveIntensity = Math.min(0.9, prevIntensity + 0.08);
                        }
                    }, 80);
                }
            });
        }
        if (this.hp <= 0 && !this.isDestroyed) {
            this.destroy();
        }
    }

    update(dt) {
        this.lifetime -= dt;
        if (this.lifetime <= 0 && !this.isDestroyed) {
            this.destroy();
        }
    }

    destroy() {
        if (this.isDestroyed) return;
        this.isDestroyed = true;
        this.scene.remove(this.mesh);
        if (window.gameEngine) {
            window.gameEngine.spawnExplosionEffect(this.position.clone().add(new THREE.Vector3(0, 1.4, 0)));
            const map = window.gameEngine.map;
            if (map) {
                if (typeof map.removeCollider === 'function') map.removeCollider(this.collider);
                else {
                    const idx = map.colliders.indexOf(this.collider);
                    if (idx !== -1) map.colliders.splice(idx, 1);
                }
            }
        }
    }
}

// Loot Metadata Catalog for HUD, Nearby Loot Strip & Interactive Tactical Backpack
const LOOT_META = {
    GUN_AK47:   { label: 'AK-47 Rifle',      icon: '🔥', category: 'weapon',     rarity: 'epic',      defaultQty: 1  },
    GUN_AWM:    { label: 'AWM Sniper',       icon: '🎯', category: 'weapon',     rarity: 'legendary', defaultQty: 1  },
    GUN_SPAS12: { label: 'SPAS-12 Shotgun',  icon: '💥', category: 'weapon',     rarity: 'rare',      defaultQty: 1  },
    GUN_DEAGLE: { label: 'Desert Eagle',     icon: '🔫', category: 'weapon',     rarity: 'rare',      defaultQty: 1  },
    AMMO:       { label: 'Ammo Pack',        icon: '🟡', category: 'ammo',       rarity: 'common',    defaultQty: 30 },
    GRENADE:    { label: 'Frag Grenade',     icon: '💣', category: 'throwable',  rarity: 'rare',      defaultQty: 1  },
    MEDKIT:     { label: 'Field Medkit',     icon: '🩹', category: 'medical',    rarity: 'rare',      defaultQty: 1  },
    ARMOR:      { label: 'Kevlar Vest',      icon: '🦺', category: 'armor',      rarity: 'epic',      defaultQty: 1  },
    GLOO_WALL:  { label: 'Gloo Wall',        icon: '🧊', category: 'tactical',   rarity: 'epic',      defaultQty: 2  },
    LOOT_BOX:   { label: 'Supply Lootbox',   icon: '📦', category: 'crate',      rarity: 'legendary', defaultQty: 1  },
    DEATH_BOX:  { label: 'Enemy Deathbox',   icon: '💀', category: 'crate',      rarity: 'legendary', defaultQty: 1  },
    AIRDROP:    { label: 'Airdrop Crate',    icon: '🪂', category: 'crate',      rarity: 'legendary', defaultQty: 1  }
};

// Ground Loot, Tactical Lootboxes & Death Boxes
class LootManager {
    constructor(scene) {
        this.scene = scene;
        this.lootItems = [];
        this._nextId = 1;
        this._shared = null;
    }

    _ensureSharedAssets() {
        if (this._shared) return this._shared;
        const grBodyGeom = new THREE.SphereGeometry(0.22, 8, 6);
        grBodyGeom.scale(1.0, 1.32, 1.0);
        this._shared = {
            ringNormal: new THREE.RingGeometry(0.42, 0.58, 12),
            ringLarge:  new THREE.RingGeometry(0.58, 0.76, 12),
            ringMats:   new Map(),
            glooGeom:   new THREE.CylinderGeometry(0.2, 0.2, 0.56, 8),
            glooMat:    new THREE.MeshStandardMaterial({ color: 0x06B6D4, emissive: 0x0891B2, emissiveIntensity: 0.55, metalness: 0.65, roughness: 0.2 }),
            grBodyGeom,
            grBodyMat:  new THREE.MeshStandardMaterial({ color: 0x166534, emissive: 0x14532D, emissiveIntensity: 0.35, metalness: 0.55, roughness: 0.38 }),
            grPinGeom:  new THREE.CylinderGeometry(0.06, 0.06, 0.14, 6),
            grPinMat:   new THREE.MeshStandardMaterial({ color: 0xFACC15, metalness: 0.85, roughness: 0.2 }),
            ammoCrateG: new THREE.BoxGeometry(0.46, 0.28, 0.32),
            ammoCrateM: new THREE.MeshStandardMaterial({ color: 0x3F6212, roughness: 0.55, metalness: 0.35 }),
            ammoBandG:  new THREE.BoxGeometry(0.48, 0.08, 0.34),
            ammoBandM:  new THREE.MeshStandardMaterial({ color: 0xFACC15, emissive: 0xCA8A04, emissiveIntensity: 0.4, metalness: 0.65 }),
            medCaseG:   new THREE.BoxGeometry(0.48, 0.32, 0.36),
            medCaseM:   new THREE.MeshStandardMaterial({ color: 0xF8FAFC, roughness: 0.35, metalness: 0.1 }),
            medCrossHG: new THREE.BoxGeometry(0.24, 0.06, 0.38),
            medCrossVG: new THREE.BoxGeometry(0.06, 0.22, 0.38),
            medCrossM:  new THREE.MeshBasicMaterial({ color: 0xEF4444 }),
            vestPlateG: new THREE.BoxGeometry(0.48, 0.52, 0.24),
            vestPlateM: new THREE.MeshStandardMaterial({ color: 0x1E3A8A, emissive: 0x1D4ED8, emissiveIntensity: 0.35, roughness: 0.4, metalness: 0.5 }),
            vestBadgeG: new THREE.BoxGeometry(0.28, 0.14, 0.27),
            vestBadgeM: new THREE.MeshStandardMaterial({ color: 0x38BDF8, emissive: 0x0284C7, emissiveIntensity: 0.5 }),
            boxChestG:  new THREE.BoxGeometry(0.88, 0.52, 0.62),
            boxChestM:  new THREE.MeshStandardMaterial({ color: 0x0F172A, metalness: 0.62, roughness: 0.32 }),
            boxLidG:    new THREE.BoxGeometry(0.92, 0.12, 0.66),
            boxLidM:    new THREE.MeshStandardMaterial({ color: 0xD97706, emissive: 0xB45309, emissiveIntensity: 0.42, metalness: 0.72, roughness: 0.24 }),
            boxLatchG:  new THREE.BoxGeometry(0.22, 0.16, 0.68),
            boxLatchM:  new THREE.MeshBasicMaterial({ color: 0x38BDF8 }),
            fallbackGunG: new THREE.BoxGeometry(0.82, 0.22, 0.24),
            fallbackBoxG: new THREE.BoxGeometry(0.4, 0.35, 0.4),
            fallbackMats: new Map()
        };
        return this._shared;
    }

    _getRingMat(color) {
        const s = this._ensureSharedAssets();
        if (!s.ringMats.has(color)) {
            s.ringMats.set(color, new THREE.MeshBasicMaterial({
                color,
                side: THREE.DoubleSide,
                transparent: true,
                opacity: 0.85
            }));
        }
        return s.ringMats.get(color);
    }

    _getFallbackMat(color) {
        const s = this._ensureSharedAssets();
        if (!s.fallbackMats.has(color)) {
            s.fallbackMats.set(color, new THREE.MeshStandardMaterial({
                color,
                emissive: color,
                emissiveIntensity: 0.38,
                roughness: 0.3
            }));
        }
        return s.fallbackMats.get(color);
    }

    _getMeta(type) {
        return LOOT_META[type] || { label: type, icon: '📦', category: 'misc', rarity: 'common', defaultQty: 1 };
    }

    spawnGroundItem(type, pos, options = {}) {
        const s = this._ensureSharedAssets();
        const meta = this._getMeta(type);
        const group = new THREE.Group();
        group.position.copy(pos);
        group.position.y = Math.max(0.28, pos.y);

        let mesh = null;
        let color = 0xF59E0B;

        if (type.startsWith('GUN_') && window.blenderAssetLoader) {
            color = (type === 'GUN_AWM') ? 0xFACC15 : ((type === 'GUN_AK47') ? 0xF97316 : 0x38BDF8);
            mesh = window.blenderAssetLoader.createWeaponInstance(type);
            if (mesh) {
                mesh.position.set(0, 0.22, 0);
                mesh.scale.set(1.45, 1.45, 1.45);
                group.add(mesh);
            }
        } else if (type === 'GLOO_WALL') {
            color = 0x06B6D4;
            mesh = new THREE.Mesh(s.glooGeom, s.glooMat);
            mesh.position.y = 0.28;
            group.add(mesh);
        } else if (type === 'GRENADE') {
            color = 0x22C55E;
            const grGroup = new THREE.Group();
            const bodyMesh = new THREE.Mesh(s.grBodyGeom, s.grBodyMat);
            bodyMesh.position.y = 0.28;
            grGroup.add(bodyMesh);
            const pinMesh = new THREE.Mesh(s.grPinGeom, s.grPinMat);
            pinMesh.position.y = 0.50;
            grGroup.add(pinMesh);
            mesh = grGroup;
            group.add(mesh);
        } else if (type === 'AMMO') {
            color = 0xEAB308;
            const ammoGroup = new THREE.Group();
            const crate = new THREE.Mesh(s.ammoCrateG, s.ammoCrateM);
            crate.position.y = 0.20;
            ammoGroup.add(crate);
            const stripe = new THREE.Mesh(s.ammoBandG, s.ammoBandM);
            stripe.position.y = 0.24;
            ammoGroup.add(stripe);
            mesh = ammoGroup;
            group.add(mesh);
        } else if (type === 'MEDKIT') {
            color = 0xEF4444;
            const medGroup = new THREE.Group();
            const caseMesh = new THREE.Mesh(s.medCaseG, s.medCaseM);
            caseMesh.position.y = 0.22;
            medGroup.add(caseMesh);
            const crossH = new THREE.Mesh(s.medCrossHG, s.medCrossM);
            crossH.position.y = 0.22;
            const crossV = new THREE.Mesh(s.medCrossVG, s.medCrossM);
            crossV.position.y = 0.22;
            medGroup.add(crossH, crossV);
            mesh = medGroup;
            group.add(mesh);
        } else if (type === 'ARMOR') {
            color = 0x60A5FA;
            const vestGroup = new THREE.Group();
            const plate = new THREE.Mesh(s.vestPlateG, s.vestPlateM);
            plate.position.y = 0.32;
            vestGroup.add(plate);
            const badge = new THREE.Mesh(s.vestBadgeG, s.vestBadgeM);
            badge.position.y = 0.36;
            vestGroup.add(badge);
            mesh = vestGroup;
            group.add(mesh);
        } else if (type === 'LOOT_BOX') {
            color = 0xFACC15;
            const boxGroup = new THREE.Group();
            const chest = new THREE.Mesh(s.boxChestG, s.boxChestM);
            chest.position.y = 0.28;
            boxGroup.add(chest);
            const lid = new THREE.Mesh(s.boxLidG, s.boxLidM);
            lid.position.y = 0.55;
            boxGroup.add(lid);
            const latch = new THREE.Mesh(s.boxLatchG, s.boxLatchM);
            latch.position.y = 0.42;
            boxGroup.add(latch);
            mesh = boxGroup;
            group.add(mesh);
        }

        if (!mesh) {
            const geom = type.startsWith('GUN_') ? s.fallbackGunG : s.fallbackBoxG;
            const box = new THREE.Mesh(geom, this._getFallbackMat(color));
            box.position.y = 0.25;
            group.add(box);
        }

        // Crisp colored ground glow ring (shared geometry & material!)
        const ring = new THREE.Mesh(type === 'LOOT_BOX' ? s.ringLarge : s.ringNormal, this._getRingMat(color));
        ring.rotation.x = -Math.PI / 2;
        ring.position.y = 0.04;
        group.add(ring);

        this.scene.add(group);
        const entry = {
            id: this._nextId++,
            type: type,
            label: meta.label,
            icon: meta.icon,
            category: meta.category,
            rarity: meta.rarity,
            qty: (typeof options.qty === 'number' && options.qty > 0) ? options.qty : meta.defaultQty,
            pickupBlockUntil: options.pickupBlockUntil || 0,
            mesh: group,
            pos: group.position,
            initialY: group.position.y,
            hoverOffset: Math.random() * Math.PI * 2
        };
        this.lootItems.push(entry);
        return entry;
    }

    spawnDroppedItem(type, playerPos, facingYaw = 0, qty = null) {
        const spreadAngle = (Math.random() - 0.5) * 0.7;
        const yaw = facingYaw + spreadAngle;
        const dist = 1.65 + Math.random() * 0.45;
        const dropPos = new THREE.Vector3(
            playerPos.x - Math.sin(yaw) * dist,
            Math.max(0.28, playerPos.y + 0.15),
            playerPos.z - Math.cos(yaw) * dist
        );
        return this.spawnGroundItem(type, dropPos, {
            qty: qty || undefined,
            pickupBlockUntil: performance.now() + 2800
        });
    }

    // Spawn classic Free Fire Death Box when an enemy dies
    spawnDeathBox(pos, killerName = "") {
        const meta = this._getMeta('DEATH_BOX');
        const group = new THREE.Group();
        group.position.copy(pos);
        group.position.y = Math.max(0.4, pos.y);

        let blenderBox = null;
        if (window.blenderAssetLoader && window.blenderAssetLoader.models['airdrop_crate']) {
            blenderBox = window.blenderAssetLoader.createAirdropInstance(0, 0, 0);
            if (blenderBox) {
                blenderBox.scale.set(0.65, 0.65, 0.65);
                group.add(blenderBox);
            }
        }

        if (!blenderBox) {
            const boxGeom = new THREE.BoxGeometry(0.9, 0.7, 0.9);
            const boxMat = new THREE.MeshStandardMaterial({
                color: 0xD97706,
                metalness: 0.8,
                roughness: 0.25,
                emissive: 0x78350F,
                emissiveIntensity: 0.4
            });
            const box = new THREE.Mesh(boxGeom, boxMat);
            group.add(box);
        }

        const beamGeom = new THREE.CylinderGeometry(0.12, 0.4, 18, 12, 1, true);
        const beamMat = new THREE.MeshBasicMaterial({
            color: 0xFDE047,
            transparent: true,
            opacity: 0.45,
            side: THREE.DoubleSide
        });
        const beam = new THREE.Mesh(beamGeom, beamMat);
        beam.position.y = 9;
        group.add(beam);

        this.scene.add(group);
        this.lootItems.push({
            id: this._nextId++,
            type: 'DEATH_BOX',
            label: killerName ? `${killerName}'s Box` : meta.label,
            icon: meta.icon,
            category: meta.category,
            rarity: meta.rarity,
            qty: 1,
            pickupBlockUntil: 0,
            mesh: group,
            pos: group.position,
            initialY: group.position.y,
            hoverOffset: 0
        });
    }

    // Spawn high-tier Parachute Airdrop Box
    spawnAirdrop(pos) {
        const meta = this._getMeta('AIRDROP');
        const group = new THREE.Group();
        group.position.copy(pos);

        let blenderCrate = null;
        if (window.blenderAssetLoader && window.blenderAssetLoader.models['airdrop_crate']) {
            blenderCrate = window.blenderAssetLoader.createAirdropInstance(0, 0, 0);
            if (blenderCrate) {
                blenderCrate.scale.set(1.2, 1.2, 1.2);
                group.add(blenderCrate);
            }
        }

        if (!blenderCrate) {
            const crateGeom = new THREE.BoxGeometry(1.6, 1.4, 1.6);
            const crateMat = new THREE.MeshStandardMaterial({
                color: 0x991B1B,
                roughness: 0.4,
                metalness: 0.3
            });
            const crate = new THREE.Mesh(crateGeom, crateMat);
            group.add(crate);
        }

        const beamGeom = new THREE.CylinderGeometry(0.2, 0.5, 45, 12, 1, true);
        const beamMat = new THREE.MeshBasicMaterial({
            color: 0xFACC15,
            transparent: true,
            opacity: 0.65,
            side: THREE.DoubleSide
        });
        const beam = new THREE.Mesh(beamGeom, beamMat);
        beam.position.y = 22.5;
        group.add(beam);

        this.scene.add(group);
        this.lootItems.push({
            id: this._nextId++,
            type: 'AIRDROP',
            label: meta.label,
            icon: meta.icon,
            category: meta.category,
            rarity: meta.rarity,
            qty: 1,
            pickupBlockUntil: 0,
            mesh: group,
            pos: group.position,
            initialY: group.position.y,
            hoverOffset: 0
        });
    }

    getNearbyItems(playerPos, radius = 6.0) {
        if (!playerPos) return [];
        const nearby = [];
        for (let i = 0; i < this.lootItems.length; i++) {
            const item = this.lootItems[i];
            const dx = playerPos.x - item.pos.x;
            const dz = playerPos.z - item.pos.z;
            const dy = Math.abs((playerPos.y + 0.5) - item.pos.y);
            if (dy > 2.4) continue;
            const dist = Math.hypot(dx, dz);
            if (dist <= radius) {
                nearby.push({
                    id: item.id,
                    type: item.type,
                    label: item.label,
                    icon: item.icon,
                    category: item.category,
                    rarity: item.rarity,
                    qty: item.qty,
                    dist: dist
                });
            }
        }
        nearby.sort((a, b) => a.dist - b.dist);
        return nearby;
    }

    removeItemById(id) {
        const idx = this.lootItems.findIndex(it => it.id === id);
        if (idx === -1) return null;
        const [removed] = this.lootItems.splice(idx, 1);
        if (removed.mesh) this.scene.remove(removed.mesh);
        return removed;
    }

    update(dt, playerPos, onPickup) {
        const nowMs = performance.now();
        const now = nowMs * 0.0022;
        const px = playerPos ? playerPos.x : 0;
        const py = playerPos ? playerPos.y : 0;
        const pz = playerPos ? playerPos.z : 0;

        for (let i = this.lootItems.length - 1; i >= 0; i--) {
            const item = this.lootItems[i];
            const dx = px - item.pos.x;
            const dz = pz - item.pos.z;
            const distSq = dx * dx + dz * dz;

            // Distance culling: keep Airdrops/DeathBoxes visible far away, cull small loot past 115m for 60fps!
            const isBeaconCrate = (item.type === 'AIRDROP' || item.type === 'DEATH_BOX');
            const shouldShow = isBeaconCrate || distSq < (115 * 115);
            if (item.mesh.visible !== shouldShow) {
                item.mesh.visible = shouldShow;
            }
            if (!shouldShow) continue;

            // Gentle hovering animation for nearby loose loot only (< 55m)
            if (!isBeaconCrate && item.type !== 'LOOT_BOX' && distSq < (55 * 55)) {
                item.mesh.rotation.y += 1.5 * dt;
                item.mesh.position.y = item.initialY + Math.sin(now + item.hoverOffset) * 0.10;
            }

            // Skip auto-pickup while a freshly-dropped item is in its drop cooldown
            if (item.pickupBlockUntil && nowMs < item.pickupBlockUntil) {
                continue;
            }

            // Proximity auto-pickup check (1.65m horizontal & same floor)
            if (distSq < (1.65 * 1.65)) {
                const dy = Math.abs((py + 0.5) - item.pos.y);
                if (dy < 1.8 && onPickup) {
                    const consumed = onPickup(item.type, item.qty, item);
                    if (consumed) {
                        this.scene.remove(item.mesh);
                        this.lootItems.splice(i, 1);
                    }
                }
            }
        }
    }
}

window.LOOT_META = LOOT_META;
window.WEAPON_TYPES = WEAPON_TYPES;
window.WeaponInventory = WeaponInventory;
window.ActiveGrenade = ActiveGrenade;
window.LootManager = LootManager;
window.GlooWallInstance = GlooWallInstance;
