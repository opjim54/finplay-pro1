/**
 * FynPlay Strike Arena — Complete 36-Weapon Mini Militia Arsenal, 4 Grenade Types,
 * Per-Weapon Scopes, Pickups, & 15-Slot Soldier Customization Registry.
 */
window.StrikeArsenal = (function () {
  'use strict';

  const SCOPE_PRESETS = {
    IRON: { type: 'IRON', label: 'Iron Sights', zoomLevel: 1.15, viewScale: 0.90, lookAheadPx: 145, spreadMult: 0.78, reticleColor: '#FDE047' },
    REDDOT: { type: 'REDDOT', label: 'Red Dot 1.5x', zoomLevel: 1.5, viewScale: 0.80, lookAheadPx: 190, spreadMult: 0.62, reticleColor: '#EF4444' },
    HOLO: { type: 'HOLO', label: 'Holo Sight 2.0x', zoomLevel: 2.0, viewScale: 0.72, lookAheadPx: 235, spreadMult: 0.52, reticleColor: '#38BDF8' },
    ACOG: { type: 'ACOG', label: 'ACOG 3.0x', zoomLevel: 3.0, viewScale: 0.62, lookAheadPx: 295, spreadMult: 0.36, reticleColor: '#4ADE80' },
    SNIPER: { type: 'SNIPER', label: 'Optic 4.5x', zoomLevel: 4.5, viewScale: 0.50, lookAheadPx: 380, spreadMult: 0.16, reticleColor: '#38BDF8' },
    LAUNCHER: { type: 'LAUNCHER', label: 'Rangefinder 2.2x', zoomLevel: 2.2, viewScale: 0.68, lookAheadPx: 260, spreadMult: 0.55, reticleColor: '#F97316' }
  };

  function makeScope(key, overrides) {
    return Object.assign({}, SCOPE_PRESETS[key] || SCOPE_PRESETS.IRON, overrides || {});
  }

  const WEAPONS = {
    // ── ASSAULT RIFLES (7) ──
    ar_strike: {
      id: 'ar_strike', name: 'M4A1 Strike', category: 'Assault', artType: 'ar_m4',
      damage: 21, fireRateMs: 112, bulletSpeed: 1080, range: 980, magSize: 30, reserveAmmo: 150, reloadMs: 1350,
      recoil: 1.8, spreadDeg: 3.0, pellets: 1, sfx: 'rifle_fire',
      bodyColor: '#334155', accentColor: '#38BDF8', trimColor: '#0F172A', tracerColor: '#FDE047',
      weightSpeedMult: 0.98, scope: makeScope('HOLO')
    },
    ar_heavy: {
      id: 'ar_heavy', name: 'AK-47 Kalash', category: 'Assault', artType: 'ar_ak',
      damage: 27, fireRateMs: 135, bulletSpeed: 1040, range: 960, magSize: 30, reserveAmmo: 150, reloadMs: 1500,
      recoil: 2.7, spreadDeg: 4.0, pellets: 1, sfx: 'rifle_fire',
      bodyColor: '#3F3F46', accentColor: '#F59E0B', trimColor: '#78350F', tracerColor: '#FBBF24',
      weightSpeedMult: 0.95, scope: makeScope('REDDOT')
    },
    ar_scar: {
      id: 'ar_scar', name: 'SCAR-L Mk16', category: 'Assault', artType: 'ar_scar',
      damage: 25, fireRateMs: 120, bulletSpeed: 1120, range: 1050, magSize: 30, reserveAmmo: 150, reloadMs: 1400,
      recoil: 2.0, spreadDeg: 2.6, pellets: 1, sfx: 'rifle_fire',
      bodyColor: '#D97706', accentColor: '#FEF08A', trimColor: '#78350F', tracerColor: '#FDE047',
      weightSpeedMult: 0.96, scope: makeScope('ACOG')
    },
    ar_famas: {
      id: 'ar_famas', name: 'FAMAS F1', category: 'Assault', artType: 'ar_bullpup',
      damage: 19, fireRateMs: 88, bulletSpeed: 1060, range: 920, magSize: 28, reserveAmmo: 140, reloadMs: 1300,
      recoil: 1.7, spreadDeg: 3.4, pellets: 1, sfx: 'rifle_fire',
      bodyColor: '#1E293B', accentColor: '#22C55E', trimColor: '#0F172A', tracerColor: '#86EFAC',
      weightSpeedMult: 0.99, scope: makeScope('REDDOT')
    },
    ar_tavor: {
      id: 'ar_tavor', name: 'TAR-21 Tavor', category: 'Assault', artType: 'ar_bullpup',
      damage: 23, fireRateMs: 105, bulletSpeed: 1100, range: 990, magSize: 32, reserveAmmo: 160, reloadMs: 1380,
      recoil: 1.9, spreadDeg: 2.9, pellets: 1, sfx: 'rifle_fire',
      bodyColor: '#4D7C0F', accentColor: '#A3E635', trimColor: '#1A2E05', tracerColor: '#BEF264',
      weightSpeedMult: 0.97, scope: makeScope('HOLO')
    },
    ar_aug: {
      id: 'ar_aug', name: 'Steyr AUG A3', category: 'Assault', artType: 'ar_bullpup',
      damage: 24, fireRateMs: 118, bulletSpeed: 1140, range: 1060, magSize: 30, reserveAmmo: 150, reloadMs: 1420,
      recoil: 1.8, spreadDeg: 2.3, pellets: 1, sfx: 'rifle_fire',
      bodyColor: '#365314', accentColor: '#4ADE80', trimColor: '#1E293B', tracerColor: '#A7F3D0',
      weightSpeedMult: 0.97, scope: makeScope('ACOG', { zoomLevel: 2.6, viewScale: 0.65 })
    },
    ar_m16: {
      id: 'ar_m16', name: 'M16A4 Marksman', category: 'Assault', artType: 'ar_m4',
      damage: 28, fireRateMs: 145, bulletSpeed: 1160, range: 1100, magSize: 24, reserveAmmo: 120, reloadMs: 1360,
      recoil: 2.1, spreadDeg: 2.1, pellets: 1, sfx: 'rifle_fire',
      bodyColor: '#1F2937', accentColor: '#60A5FA', trimColor: '#0F172A', tracerColor: '#93C5FD',
      weightSpeedMult: 0.96, scope: makeScope('ACOG')
    },

    // ── PISTOLS & SIDEARMS (6) ──
    pistol_tactical: {
      id: 'pistol_tactical', name: 'Glock 18C', category: 'Pistol', artType: 'pistol',
      damage: 18, fireRateMs: 155, bulletSpeed: 920, range: 720, magSize: 17, reserveAmmo: 102, reloadMs: 950,
      recoil: 1.3, spreadDeg: 3.2, pellets: 1, sfx: 'pistol_fire',
      bodyColor: '#334155', accentColor: '#94A3B8', trimColor: '#0F172A', tracerColor: '#FDE047',
      weightSpeedMult: 1.04, scope: makeScope('IRON')
    },
    pistol_dual: {
      id: 'pistol_dual', name: 'Dual Berettas', category: 'Pistol', artType: 'dual_pistol',
      damage: 16, fireRateMs: 115, bulletSpeed: 930, range: 740, magSize: 26, reserveAmmo: 130, reloadMs: 1250,
      recoil: 1.4, spreadDeg: 4.5, pellets: 1, sfx: 'pistol_fire',
      bodyColor: '#475569', accentColor: '#E2E8F0', trimColor: '#1E293B', tracerColor: '#FEF08A',
      weightSpeedMult: 1.05, scope: makeScope('IRON')
    },
    pistol_desert: {
      id: 'pistol_desert', name: 'Desert Eagle .50', category: 'Pistol', artType: 'deagle',
      damage: 44, fireRateMs: 280, bulletSpeed: 1080, range: 860, magSize: 7, reserveAmmo: 49, reloadMs: 1150,
      recoil: 3.4, spreadDeg: 2.4, pellets: 1, sfx: 'pistol_fire',
      bodyColor: '#E2E8F0', accentColor: '#F59E0B', trimColor: '#334155', tracerColor: '#FDE047',
      weightSpeedMult: 1.02, scope: makeScope('REDDOT')
    },
    pistol_magnum: {
      id: 'pistol_magnum', name: '.44 Python Magnum', category: 'Pistol', artType: 'revolver',
      damage: 52, fireRateMs: 320, bulletSpeed: 1120, range: 900, magSize: 6, reserveAmmo: 42, reloadMs: 1300,
      recoil: 3.8, spreadDeg: 2.0, pellets: 1, sfx: 'pistol_fire',
      bodyColor: '#94A3B8', accentColor: '#38BDF8', trimColor: '#78350F', tracerColor: '#FEF08A',
      weightSpeedMult: 1.02, scope: makeScope('IRON')
    },
    pistol_silenced: {
      id: 'pistol_silenced', name: 'USP SpecOps', category: 'Pistol', artType: 'pistol',
      damage: 24, fireRateMs: 185, bulletSpeed: 980, range: 820, magSize: 12, reserveAmmo: 84, reloadMs: 1000,
      recoil: 1.1, spreadDeg: 1.8, pellets: 1, sfx: 'pistol_fire',
      bodyColor: '#0F172A', accentColor: '#10B981', trimColor: '#334155', tracerColor: '#6EE7B7',
      weightSpeedMult: 1.04, scope: makeScope('REDDOT')
    },
    pistol_flare: {
      id: 'pistol_flare', name: 'Scorch Flare Gun', category: 'Pistol', artType: 'deagle',
      damage: 48, fireRateMs: 420, bulletSpeed: 760, range: 760, magSize: 4, reserveAmmo: 24, reloadMs: 1200,
      recoil: 2.5, spreadDeg: 2.5, pellets: 1, explosiveRadius: 58, isFlame: true, sfx: 'rocket_fire',
      bodyColor: '#DC2626', accentColor: '#FACC15', trimColor: '#7F1D1D', tracerColor: '#FB923C',
      weightSpeedMult: 1.03, scope: makeScope('IRON')
    },

    // ── SUBMACHINE GUNS (6) ──
    smg_uzi: {
      id: 'smg_uzi', name: 'Micro Uzi', category: 'SMG', artType: 'smg_uzi',
      damage: 14, fireRateMs: 68, bulletSpeed: 960, range: 760, magSize: 32, reserveAmmo: 192, reloadMs: 1180,
      recoil: 1.2, spreadDeg: 5.0, pellets: 1, sfx: 'smg_fire',
      bodyColor: '#1E293B', accentColor: '#94A3B8', trimColor: '#0F172A', tracerColor: '#FDE047',
      weightSpeedMult: 1.04, scope: makeScope('IRON')
    },
    smg_dual_uzi: {
      id: 'smg_dual_uzi', name: 'Dual Micro Uzis', category: 'SMG', artType: 'dual_uzi',
      damage: 13, fireRateMs: 46, bulletSpeed: 960, range: 740, magSize: 60, reserveAmmo: 240, reloadMs: 1550,
      recoil: 1.4, spreadDeg: 6.8, pellets: 1, sfx: 'smg_fire',
      bodyColor: '#334155', accentColor: '#F59E0B', trimColor: '#0F172A', tracerColor: '#FEF08A',
      weightSpeedMult: 1.01, scope: makeScope('IRON')
    },
    smg_mp5: {
      id: 'smg_mp5', name: 'MP5 Tactical', category: 'SMG', artType: 'smg_mp5',
      damage: 17, fireRateMs: 82, bulletSpeed: 1000, range: 820, magSize: 30, reserveAmmo: 180, reloadMs: 1200,
      recoil: 1.3, spreadDeg: 3.4, pellets: 1, sfx: 'smg_fire',
      bodyColor: '#0F172A', accentColor: '#38BDF8', trimColor: '#334155', tracerColor: '#7DD3FC',
      weightSpeedMult: 1.02, scope: makeScope('HOLO')
    },
    smg_p90: {
      id: 'smg_p90', name: 'FN P90 Rush', category: 'SMG', artType: 'smg_p90',
      damage: 16, fireRateMs: 65, bulletSpeed: 1020, range: 840, magSize: 50, reserveAmmo: 200, reloadMs: 1450,
      recoil: 1.2, spreadDeg: 3.8, pellets: 1, sfx: 'smg_fire',
      bodyColor: '#374151', accentColor: '#F59E0B', trimColor: '#111827', tracerColor: '#FDE047',
      weightSpeedMult: 1.01, scope: makeScope('REDDOT')
    },
    smg_vector: {
      id: 'smg_vector', name: 'KRISS Vector .45', category: 'SMG', artType: 'smg_vector',
      damage: 18, fireRateMs: 62, bulletSpeed: 1010, range: 800, magSize: 28, reserveAmmo: 168, reloadMs: 1150,
      recoil: 0.9, spreadDeg: 3.2, pellets: 1, sfx: 'smg_fire',
      bodyColor: '#E2E8F0', accentColor: '#2563EB', trimColor: '#1E293B', tracerColor: '#60A5FA',
      weightSpeedMult: 1.03, scope: makeScope('HOLO')
    },
    smg_ump45: {
      id: 'smg_ump45', name: 'UMP-45 Striker', category: 'SMG', artType: 'smg_mp5',
      damage: 21, fireRateMs: 102, bulletSpeed: 990, range: 850, magSize: 25, reserveAmmo: 150, reloadMs: 1220,
      recoil: 1.6, spreadDeg: 3.0, pellets: 1, sfx: 'smg_fire',
      bodyColor: '#334155', accentColor: '#22C55E', trimColor: '#0F172A', tracerColor: '#86EFAC',
      weightSpeedMult: 1.01, scope: makeScope('REDDOT')
    },

    // ── SHOTGUNS (4) ──
    sg_pump: {
      id: 'sg_pump', name: 'SPAS-12 Pump', category: 'Shotgun', artType: 'shotgun',
      damage: 16, fireRateMs: 620, bulletSpeed: 940, range: 520, magSize: 8, reserveAmmo: 40, reloadMs: 1550,
      recoil: 4.0, spreadDeg: 11.5, pellets: 6, sfx: 'shotgun_fire',
      bodyColor: '#1E293B', accentColor: '#F97316', trimColor: '#0F172A', tracerColor: '#FED7AA',
      weightSpeedMult: 0.95, scope: makeScope('IRON')
    },
    sg_auto: {
      id: 'sg_auto', name: 'AA-12 Drum Auto', category: 'Shotgun', artType: 'shotgun_drum',
      damage: 14, fireRateMs: 250, bulletSpeed: 920, range: 480, magSize: 16, reserveAmmo: 64, reloadMs: 1800,
      recoil: 3.2, spreadDeg: 13.0, pellets: 5, sfx: 'shotgun_fire',
      bodyColor: '#334155', accentColor: '#EF4444', trimColor: '#0F172A', tracerColor: '#FCA5A5',
      weightSpeedMult: 0.92, scope: makeScope('REDDOT')
    },
    sg_double: {
      id: 'sg_double', name: 'Sawed-Off Twin', category: 'Shotgun', artType: 'shotgun_double',
      damage: 20, fireRateMs: 420, bulletSpeed: 960, range: 440, magSize: 2, reserveAmmo: 28, reloadMs: 1100,
      recoil: 4.8, spreadDeg: 14.0, pellets: 7, sfx: 'shotgun_fire',
      bodyColor: '#475569', accentColor: '#D97706', trimColor: '#78350F', tracerColor: '#FDE047',
      weightSpeedMult: 1.0, scope: makeScope('IRON')
    },
    sg_riot: {
      id: 'sg_riot', name: 'M1014 Riot Breacher', category: 'Shotgun', artType: 'shotgun',
      damage: 17, fireRateMs: 310, bulletSpeed: 970, range: 540, magSize: 8, reserveAmmo: 48, reloadMs: 1450,
      recoil: 3.5, spreadDeg: 10.5, pellets: 6, sfx: 'shotgun_fire',
      bodyColor: '#0F172A', accentColor: '#38BDF8', trimColor: '#334155', tracerColor: '#BAE6FD',
      weightSpeedMult: 0.95, scope: makeScope('REDDOT')
    },

    // ── SNIPER RIFLES (4) ──
    snp_bolt: {
      id: 'snp_bolt', name: 'AWM Magnum Sniper', category: 'Sniper', artType: 'sniper_bolt',
      damage: 86, fireRateMs: 880, bulletSpeed: 1650, range: 1750, magSize: 5, reserveAmmo: 25, reloadMs: 1750,
      recoil: 4.4, spreadDeg: 0.4, pellets: 1, sfx: 'sniper_fire', laserSight: true, laserColor: '#22C55E',
      bodyColor: '#15803D', accentColor: '#4ADE80', trimColor: '#0F172A', tracerColor: '#BBF7D0',
      weightSpeedMult: 0.90, scope: makeScope('SNIPER', { reticleColor: '#4ADE80' })
    },
    snp_barrett: {
      id: 'snp_barrett', name: 'Barrett M82 .50 Cal', category: 'Sniper', artType: 'sniper_heavy',
      damage: 108, fireRateMs: 980, bulletSpeed: 1850, range: 1950, magSize: 5, reserveAmmo: 20, reloadMs: 1950,
      recoil: 5.5, spreadDeg: 0.3, pellets: 1, pierce: true, sfx: 'sniper_fire', laserSight: true, laserColor: '#EF4444',
      bodyColor: '#1E293B', accentColor: '#EF4444', trimColor: '#0F172A', tracerColor: '#FCA5A5',
      weightSpeedMult: 0.85, scope: makeScope('SNIPER', { zoomLevel: 5.0, viewScale: 0.46, lookAheadPx: 410, reticleColor: '#EF4444' })
    },
    snp_dragunov: {
      id: 'snp_dragunov', name: 'SVD Dragunov', category: 'Sniper', artType: 'sniper_wood',
      damage: 58, fireRateMs: 390, bulletSpeed: 1480, range: 1550, magSize: 10, reserveAmmo: 40, reloadMs: 1550,
      recoil: 3.1, spreadDeg: 0.9, pellets: 1, sfx: 'sniper_fire', laserSight: true, laserColor: '#F59E0B',
      bodyColor: '#334155', accentColor: '#F59E0B', trimColor: '#78350F', tracerColor: '#FEF08A',
      weightSpeedMult: 0.92, scope: makeScope('SNIPER', { zoomLevel: 3.8, viewScale: 0.54, lookAheadPx: 340, reticleColor: '#F59E0B' })
    },
    snp_scout: {
      id: 'snp_scout', name: 'SSG-08 Scout', category: 'Sniper', artType: 'sniper_bolt',
      damage: 72, fireRateMs: 680, bulletSpeed: 1580, range: 1620, magSize: 8, reserveAmmo: 32, reloadMs: 1400,
      recoil: 3.0, spreadDeg: 0.5, pellets: 1, sfx: 'sniper_fire', laserSight: true, laserColor: '#38BDF8',
      bodyColor: '#475569', accentColor: '#38BDF8', trimColor: '#0F172A', tracerColor: '#BAE6FD',
      weightSpeedMult: 0.96, scope: makeScope('SNIPER', { zoomLevel: 4.0, viewScale: 0.52 })
    },

    // ── HEAVY & LAUNCHERS (5) ──
    hvy_lmg: {
      id: 'hvy_lmg', name: 'M249 SAW LMG', category: 'Heavy', artType: 'lmg',
      damage: 22, fireRateMs: 92, bulletSpeed: 1080, range: 1040, magSize: 75, reserveAmmo: 150, reloadMs: 2250,
      recoil: 2.3, spreadDeg: 4.5, pellets: 1, sfx: 'lmg_fire',
      bodyColor: '#334155', accentColor: '#22C55E', trimColor: '#1E293B', tracerColor: '#FDE047',
      weightSpeedMult: 0.87, scope: makeScope('HOLO')
    },
    hvy_minigun: {
      id: 'hvy_minigun', name: 'M134 Vulcan Minigun', category: 'Heavy', artType: 'minigun',
      damage: 16, fireRateMs: 42, bulletSpeed: 1140, range: 1020, magSize: 120, reserveAmmo: 240, reloadMs: 2500,
      recoil: 2.2, spreadDeg: 6.2, pellets: 1, sfx: 'lmg_fire',
      bodyColor: '#1E293B', accentColor: '#FACC15', trimColor: '#475569', tracerColor: '#FEF08A',
      weightSpeedMult: 0.78, scope: makeScope('IRON')
    },
    hvy_rpg: {
      id: 'hvy_rpg', name: 'RPG-7 Bazooka', category: 'Heavy', artType: 'rpg',
      damage: 115, fireRateMs: 1150, bulletSpeed: 760, range: 1400, magSize: 1, reserveAmmo: 6, reloadMs: 1850,
      recoil: 5.8, spreadDeg: 0.9, pellets: 1, explosiveRadius: 155, sfx: 'rocket_fire',
      bodyColor: '#3F6212', accentColor: '#EF4444', trimColor: '#92400E', tracerColor: '#F97316',
      weightSpeedMult: 0.85, scope: makeScope('LAUNCHER')
    },
    hvy_grenade_launcher: {
      id: 'hvy_grenade_launcher', name: 'M79 Thumper 40mm', category: 'Heavy', artType: 'grenade_launcher',
      damage: 94, fireRateMs: 760, bulletSpeed: 640, range: 1150, magSize: 3, reserveAmmo: 12, reloadMs: 1650,
      recoil: 4.5, spreadDeg: 1.5, pellets: 1, explosiveRadius: 125, isGrenadeLauncher: true, sfx: 'rocket_fire',
      bodyColor: '#334155', accentColor: '#F59E0B', trimColor: '#78350F', tracerColor: '#FB923C',
      weightSpeedMult: 0.90, scope: makeScope('LAUNCHER')
    },
    hvy_railgun: {
      id: 'hvy_railgun', name: 'Hyper Railgun X9', category: 'Heavy', artType: 'railgun',
      damage: 98, fireRateMs: 820, bulletSpeed: 2100, range: 1850, magSize: 4, reserveAmmo: 16, reloadMs: 1700,
      recoil: 3.6, spreadDeg: 0.2, pellets: 1, pierce: true, sfx: 'energy_fire', laserSight: true, laserColor: '#38BDF8',
      bodyColor: '#0F172A', accentColor: '#38BDF8', trimColor: '#1E293B', tracerColor: '#67E8F9',
      weightSpeedMult: 0.89, scope: makeScope('ACOG', { reticleColor: '#38BDF8' })
    },

    // ── SPECIAL & SCI-FI (4) ──
    spc_flame: {
      id: 'spc_flame', name: 'Inferno Flamethrower', category: 'Special', artType: 'flamethrower',
      damage: 14, fireRateMs: 62, bulletSpeed: 540, range: 350, magSize: 80, reserveAmmo: 160, reloadMs: 1800,
      recoil: 0.7, spreadDeg: 9.0, pellets: 1, isFlame: true, sfx: 'flamethrower_loop',
      bodyColor: '#DC2626', accentColor: '#FACC15', trimColor: '#1E293B', tracerColor: '#F97316',
      weightSpeedMult: 0.90, scope: makeScope('IRON')
    },
    spc_saw_launcher: {
      id: 'spc_saw_launcher', name: 'Ripper Sawgun', category: 'Special', artType: 'sawgun',
      damage: 56, fireRateMs: 390, bulletSpeed: 840, range: 1350, magSize: 6, reserveAmmo: 24, reloadMs: 1500,
      recoil: 2.5, spreadDeg: 1.5, pellets: 1, isSawBlade: true, bouncesLeft: 3, sfx: 'energy_fire',
      bodyColor: '#B91C1C', accentColor: '#E2E8F0', trimColor: '#1E293B', tracerColor: '#E2E8F0',
      weightSpeedMult: 0.93, scope: makeScope('REDDOT')
    },
    spc_tesla: {
      id: 'spc_tesla', name: 'Tesla Arc Blaster', category: 'Special', artType: 'laser',
      damage: 29, fireRateMs: 145, bulletSpeed: 1380, range: 980, magSize: 24, reserveAmmo: 96, reloadMs: 1350,
      recoil: 1.2, spreadDeg: 1.6, pellets: 1, sfx: 'energy_fire', laserSight: true, laserColor: '#2DD4BF',
      bodyColor: '#1E1B4B', accentColor: '#00F5D4', trimColor: '#312E81', tracerColor: '#5EEAD4',
      weightSpeedMult: 0.97, scope: makeScope('HOLO', { reticleColor: '#00F5D4' })
    },
    spc_plasma: {
      id: 'spc_plasma', name: 'Plasma Pulse Carbine', category: 'Special', artType: 'laser',
      damage: 26, fireRateMs: 128, bulletSpeed: 1250, range: 1020, magSize: 30, reserveAmmo: 120, reloadMs: 1350,
      recoil: 1.4, spreadDeg: 2.1, pellets: 1, sfx: 'energy_fire',
      bodyColor: '#3B0764', accentColor: '#E879F9', trimColor: '#1E1B4B', tracerColor: '#F0ABFC',
      weightSpeedMult: 0.97, scope: makeScope('HOLO', { reticleColor: '#E879F9' })
    }
  };

  // Add melee blades (brings total arsenal count cleanly to 36 weapons)
  WEAPONS.melee_machete = {
    id: 'melee_machete', name: 'Jungle Machete', category: 'Melee', artType: 'machete',
    damage: 62, fireRateMs: 360, bulletSpeed: 640, range: 64, magSize: 999, reserveAmmo: 999, reloadMs: 100,
    recoil: 0.4, spreadDeg: 0, pellets: 1, isMelee: true, sfx: 'melee_slash',
    bodyColor: '#E2E8F0', accentColor: '#F59E0B', trimColor: '#1E293B', tracerColor: '#F8FAFC',
    weightSpeedMult: 1.06, scope: makeScope('IRON')
  };
  WEAPONS.melee_katana = {
    id: 'melee_katana', name: 'Cyber Katana', category: 'Melee', artType: 'machete',
    damage: 70, fireRateMs: 340, bulletSpeed: 680, range: 70, magSize: 999, reserveAmmo: 999, reloadMs: 100,
    recoil: 0.3, spreadDeg: 0, pellets: 1, isMelee: true, sfx: 'melee_slash',
    bodyColor: '#38BDF8', accentColor: '#00F5D4', trimColor: '#0F172A', tracerColor: '#67E8F9',
    weightSpeedMult: 1.08, scope: makeScope('IRON')
  };
  WEAPONS.melee_knife = {
    id: 'melee_knife', name: 'Combat Knife', category: 'Melee', artType: 'melee',
    damage: 54, fireRateMs: 280, bulletSpeed: 620, range: 56, magSize: 999, reserveAmmo: 999, reloadMs: 100,
    recoil: 0.2, spreadDeg: 0, pellets: 1, isMelee: true, sfx: 'melee_slash',
    bodyColor: '#94A3B8', accentColor: '#EF4444', trimColor: '#0F172A', tracerColor: '#F8FAFC',
    weightSpeedMult: 1.08, scope: makeScope('IRON')
  };
  WEAPONS.hvy_m60 = {
    id: 'hvy_m60', name: 'M60 Rambo LMG', category: 'Heavy', artType: 'lmg',
    damage: 25, fireRateMs: 108, bulletSpeed: 1100, range: 1060, magSize: 65, reserveAmmo: 130, reloadMs: 2150,
    recoil: 2.6, spreadDeg: 4.2, pellets: 1, sfx: 'lmg_fire',
    bodyColor: '#1E293B', accentColor: '#F59E0B', trimColor: '#78350F', tracerColor: '#FACC15',
    weightSpeedMult: 0.86, scope: makeScope('IRON')
  };

  const GRENADES = {
    frag: {
      id: 'frag',
      name: 'Frag Grenade',
      throwSpeed: 500,
      fuseMs: 1850,
      damage: 115,
      radius: 165,
      bounciness: 0.48,
      color: '#16A34A',
      glowColor: '#F97316'
    },
    plasma: {
      id: 'plasma',
      name: 'Plasma Sticky Orb',
      throwSpeed: 500,
      fuseMs: 1450,
      damage: 130,
      radius: 155,
      bounciness: 0.25,
      color: '#2563EB',
      glowColor: '#38BDF8'
    },
    gas: {
      id: 'gas',
      name: 'Toxic Gas Grenade',
      throwSpeed: 500,
      fuseMs: 1350,
      damage: 85,
      radius: 170,
      bounciness: 0.44,
      color: '#65A30D',
      glowColor: '#A3E635'
    },
    proxy: {
      id: 'proxy',
      name: 'Proximity Mine',
      throwSpeed: 500,
      fuseMs: 16000,
      damage: 140,
      radius: 160,
      bounciness: 0.16,
      color: '#B91C1C',
      glowColor: '#EF4444'
    }
  };

  const PICKUP_TYPES = {
    HEALTH: { label: '+50 MEDKIT', color: '#22C55E', icon: '✚', respawnMs: 12000 },
    SHIELD: { label: '+75 ARMOR', color: '#38BDF8', icon: '🛡️', respawnMs: 15000 },
    AMMO: { label: 'FULL AMMO', color: '#FACC15', icon: '🔫', respawnMs: 11000 },
    GRENADE: { label: '+2 GRENADES', color: '#F97316', icon: '💣', respawnMs: 13000 },
    SPEED: { label: 'TURBO JET', color: '#A855F7', icon: '⚡', respawnMs: 18000 },
    DAMAGE: { label: '2X DAMAGE', color: '#EF4444', icon: '🔥', respawnMs: 20000 },
    WEAPON_CRATE: { label: 'SUPER WEAPON', color: '#38BDF8', icon: '★', respawnMs: 16000 }
  };

  // Mini Militia–style career ladder: 22 ranks earned with XP (kills, wins, streaks & playtime).
  // XP rules (see StrikeGameEngine.computeMatchXp): kill +10, headshot +5, melee +8, multi-kill +15,
  // win +60, top-3 +30, every match +15, 1 XP per 10 score points.
  const MILITARY_RANKS = [
    { level: 1, minXp: 0, minKills: 0, title: 'Recruit', badge: '★', color: '#94A3B8' },
    { level: 2, minXp: 150, minKills: 12, title: 'Private', badge: '★', color: '#A3E635' },
    { level: 3, minXp: 400, minKills: 33, title: 'Private First Class', badge: '★', color: '#84CC16' },
    { level: 4, minXp: 750, minKills: 62, title: 'Lance Corporal', badge: '★', color: '#4ADE80' },
    { level: 5, minXp: 1200, minKills: 100, title: 'Corporal', badge: '★', color: '#22C55E' },
    { level: 6, minXp: 1800, minKills: 150, title: 'Sergeant', badge: '★', color: '#FACC15' },
    { level: 7, minXp: 2600, minKills: 216, title: 'Staff Sergeant', badge: '★', color: '#FBBF24' },
    { level: 8, minXp: 3600, minKills: 300, title: 'Sergeant First Class', badge: '★', color: '#F59E0B' },
    { level: 9, minXp: 4800, minKills: 400, title: 'Master Sergeant', badge: '★', color: '#FB923C' },
    { level: 10, minXp: 6200, minKills: 516, title: 'First Sergeant', badge: '★', color: '#F97316' },
    { level: 11, minXp: 8000, minKills: 666, title: 'Sergeant Major', badge: '★', color: '#EA580C' },
    { level: 12, minXp: 10000, minKills: 833, title: 'Command Sergeant Major', badge: '★', color: '#DC2626' },
    { level: 13, minXp: 12500, minKills: 1041, title: 'Second Lieutenant', badge: '✦', color: '#38BDF8' },
    { level: 14, minXp: 15500, minKills: 1291, title: 'First Lieutenant', badge: '✦', color: '#0EA5E9' },
    { level: 15, minXp: 19000, minKills: 1583, title: 'Captain', badge: '✦', color: '#3B82F6' },
    { level: 16, minXp: 23000, minKills: 1916, title: 'Major', badge: '✦', color: '#6366F1' },
    { level: 17, minXp: 28000, minKills: 2333, title: 'Lieutenant Colonel', badge: '✦', color: '#8B5CF6' },
    { level: 18, minXp: 34000, minKills: 2833, title: 'Colonel', badge: '✦', color: '#A855F7' },
    { level: 19, minXp: 41000, minKills: 3416, title: 'Brigadier General', badge: '✦', color: '#C084FC' },
    { level: 20, minXp: 49000, minKills: 4083, title: 'Major General', badge: '✦', color: '#E879F9' },
    { level: 21, minXp: 58000, minKills: 4833, title: 'Lieutenant General', badge: '✦', color: '#F472B6' },
    { level: 22, minXp: 70000, minKills: 5833, title: 'General', badge: '✦', color: '#FDE047' }
  ];

  /** Rank from career XP (legacy kill-count callers are converted at ~12 XP per kill by the engine). */
  function getPlayerRank(totalXp) {
    const xp = Math.max(0, parseInt(totalXp || 0, 10) || 0);
    let idx = 0;
    for (let i = 0; i < MILITARY_RANKS.length; i++) {
      if (xp >= MILITARY_RANKS[i].minXp) idx = i;
    }
    const current = MILITARY_RANKS[idx];
    const next = MILITARY_RANKS[idx + 1] || null;
    const progress = next ? Math.min(1, Math.max(0, (xp - current.minXp) / (next.minXp - current.minXp))) : 1;
    return {
      current: current,
      next: next,
      totalXp: xp,
      totalKills: xp,
      progressPct: Math.round(progress * 100)
    };
  }

  const CUSTOMIZATION_OPTIONS = {
    skinTone: [
      { id: 'warm_sand', label: 'Warm Sand', hex: '#F1C27D' },
      { id: 'tan_commando', label: 'Bronze Tan', hex: '#C68642' },
      { id: 'fair_scout', label: 'Fair Scout', hex: '#FFDBAC' },
      { id: 'deep_oak', label: 'Deep Oak', hex: '#8D5524' },
      { id: 'cyber_pale', label: 'Arctic Pale', hex: '#E2E8F0' }
    ],
    faceType: [
      { id: 'face_hasi', label: '😊 Hasi (Happy Smile)' },
      { id: 'face_rag', label: '😡 Rag (Angry Rage)' },
      { id: 'face_smirk', label: '😏 Smirk SpecOps' },
      { id: 'face_focus', label: '🎯 Alpha Focus' },
      { id: 'determined_grit', label: 'Determined Grit' },
      { id: 'veteran_scar', label: '⚔️ Veteran Scar' }
    ],
    beardStyle: [
      { id: 'dari_clean', label: 'Clean Shaven' },
      { id: 'dari_stubble', label: 'Stubble (5 O\'Clock)' },
      { id: 'dari_goatee', label: 'Tactical Goatee' },
      { id: 'dari_full', label: 'Full Commando Beard' },
      { id: 'dari_spartan', label: 'Spartan Beard' }
    ],
    mustacheStyle: [
      { id: 'gof_none', label: 'No Mustache' },
      { id: 'gof_military', label: 'Military Chevron' },
      { id: 'gof_handlebar', label: 'Handlebar' },
      { id: 'gof_pencil', label: 'Pencil Thin' },
      { id: 'gof_walrus', label: 'Walrus Heavy' }
    ],
    hairStyle: [
      { id: 'chul_crew', label: 'Military Crew Cut', color: '#1E293B' },
      { id: 'chul_spiky', label: 'Spiky Anime Punk', color: '#78350F' },
      { id: 'chul_mohawk', label: 'Tactical Mohawk', color: '#DC2626' },
      { id: 'chul_afro', label: 'Commando Afro', color: '#1E293B' },
      { id: 'chul_sidepart', label: 'Officer Side Part', color: '#EAB308' },
      { id: 'chul_bald', label: 'Bald / Shaved', color: '#1E293B' },
      { id: 'buzz_black', label: 'Crew Black', color: '#1E293B' },
      { id: 'spiky_brown', label: 'Spiky Chestnut', color: '#78350F' },
      { id: 'mohawk_crimson', label: 'Mohawk Crimson', color: '#DC2626' },
      { id: 'blonde_ace', label: 'Ace Blonde', color: '#EAB308' },
      { id: 'silver_ghost', label: 'Ghost Silver', color: '#CBD5E1' }
    ],
    hairColor: [
      { id: 'hc_black', label: 'Midnight Black', hex: '#1E293B' },
      { id: 'hc_brown', label: 'Chestnut Brown', hex: '#78350F' },
      { id: 'hc_blonde', label: 'Golden Blonde', hex: '#EAB308' },
      { id: 'hc_crimson', label: 'Crimson Red', hex: '#DC2626' },
      { id: 'hc_silver', label: 'Ghost Silver', hex: '#CBD5E1' },
      { id: 'hc_cyan', label: 'Neon Cyan', hex: '#38BDF8' }
    ],
    headShape: [
      { id: 'standard_commando', label: 'Commando Classic' },
      { id: 'compact_scout', label: 'Compact Scout' }
    ],
    helmetType: [
      { id: 'helmet_m1', label: 'M1 Outpost Steel', color: '#365314', accent: '#22C55E' },
      { id: 'beret_red', label: 'Crimson Beret', color: '#991B1B', accent: '#FACC15' },
      { id: 'helmet_desert', label: 'Desert Kevlar', color: '#B45309', accent: '#FDE047' },
      { id: 'helmet_cyber', label: 'Cyber Ops Dome', color: '#0F172A', accent: '#38BDF8' },
      { id: 'helmet_specops', label: 'Night SpecOps', color: '#1E293B', accent: '#10B981' },
      { id: 'none', label: 'No Helmet' }
    ],
    headAccessory: [
      { id: 'nvg_quad', label: 'Quad NVG Mount' },
      { id: 'radio_headset', label: 'Tactical Comms' },
      { id: 'none', label: 'None' }
    ],
    glassesStyle: [
      { id: 'tactical_amber', label: 'Amber Goggles', color: '#F59E0B' },
      { id: 'cyan_hud', label: 'Cyan Holo Visor', color: '#38BDF8' },
      { id: 'stealth_obsidian', label: 'Obsidian Shades', color: '#0F172A' },
      { id: 'ruby_laser', label: 'Ruby Sniper Lens', color: '#EF4444' },
      { id: 'none', label: 'No Eyewear', color: '' }
    ],
    outfitColor: [
      { id: 'jungle_olive', label: 'Jungle Olive', primary: '#15803D', secondary: '#14532D' },
      { id: 'urban_navy', label: 'Urban Navy', primary: '#1D4ED8', secondary: '#1E3A8A' },
      { id: 'crimson_elite', label: 'Crimson Elite', primary: '#B91C1C', secondary: '#7F1D1D' },
      { id: 'desert_sand', label: 'Desert Khaki', primary: '#B45309', secondary: '#78350F' },
      { id: 'cyber_neon', label: 'Cyber Neon', primary: '#0F766E', secondary: '#134E4A' },
      { id: 'arctic_frost', label: 'Arctic Frost', primary: '#475569', secondary: '#1E293B' }
    ],
    vestArmor: [
      { id: 'plate_slate', label: 'Kevlar Slate', color: '#1E293B' },
      { id: 'heavy_titanium', label: 'Titanium Plate', color: '#475569' },
      { id: 'ranger_olive', label: 'Ranger Rig', color: '#3F6212' },
      { id: 'crimson_juggernaut', label: 'Juggernaut Red', color: '#7F1D1D' },
      { id: 'gold_vip', label: 'VIP Gold Trim', color: '#92400E' }
    ],
    glovesStyle: [
      { id: 'tactical_black', label: 'Tactical Black', color: '#0F172A' },
      { id: 'coyote_tan', label: 'Coyote Leather', color: '#78350F' },
      { id: 'cyan_mech', label: 'Mecha Grip', color: '#0284C7' }
    ],
    shoesBoots: [
      { id: 'combat_black', label: 'Combat Black', color: '#0F172A' },
      { id: 'desert_suede', label: 'Desert Suede', color: '#78350F' },
      { id: 'steel_toe', label: 'Steel Toe Grey', color: '#475569' }
    ],
    backpackJet: [
      { id: 'jet_emerald', label: 'Emerald Ion Jet', color: '#065F46', flame: '#34D399' },
      { id: 'jet_military_orange', label: 'Classic Rocket Jet', color: '#334155', flame: '#F97316' },
      { id: 'jet_cobalt', label: 'Cobalt Thruster', color: '#1E3A8A', flame: '#38BDF8' },
      { id: 'jet_crimson', label: 'Inferno Boost', color: '#7F1D1D', flame: '#EF4444' },
      { id: 'jet_plasma', label: 'Plasma Hyperjet', color: '#4C1D95', flame: '#E879F9' }
    ],
    beltGear: [
      { id: 'grenade_rig', label: 'Grenade Rig' },
      { id: 'ammo_pouches', label: 'Ammo Pouches' },
      { id: 'med_pack', label: 'Medic Pouch' }
    ],
    shoulderAccessory: [
      { id: 'bandolier_shells', label: 'Ammo Bandolier' },
      { id: 'pauldron_armor', label: 'Armored Pauldron' },
      { id: 'none', label: 'Clean Shoulder' }
    ],
    badgeEmblem: [
      { id: 'star_rank', label: '5-Star Commando' },
      { id: 'skull_squad', label: 'Phantom Skull' },
      { id: 'bolt_strike', label: 'Strike Bolt' }
    ]
  };

  const DEFAULT_LOADOUT = {
    primaryWeapon: 'ar_strike',
    secondaryWeapon: 'pistol_dual',
    meleeWeapon: 'melee_machete',
    grenadeType: 'frag',
    appearance: {
      skinTone: 'warm_sand',
      faceType: 'face_hasi',
      beardStyle: 'dari_clean',
      mustacheStyle: 'gof_none',
      headShape: 'standard_commando',
      hairStyle: 'chul_crew',
      hairColor: 'hc_black',
      helmetType: 'none',
      headAccessory: 'none',
      glassesStyle: 'none',
      outfitColor: 'jungle_olive',
      vestArmor: 'plate_slate',
      glovesStyle: 'tactical_black',
      shoesBoots: 'combat_black',
      backpackJet: 'jet_military_orange',
      beltGear: 'grenade_rig',
      shoulderAccessory: 'bandolier_shells',
      badgeEmblem: 'star_rank'
    }
  };

  function getWeapon(id) {
    return WEAPONS[id] || WEAPONS.ar_strike;
  }

  function getAllWeaponsList() {
    return Object.values(WEAPONS);
  }

  function getWeaponScope(wep) {
    if (!wep) return SCOPE_PRESETS.IRON;
    return wep.scope || SCOPE_PRESETS.IRON;
  }

  function getRandomLootWeaponId(excludeId) {
    const pool = Object.keys(WEAPONS).filter(function (id) {
      return !WEAPONS[id].isMelee && id !== excludeId;
    });
    if (!pool.length) return 'ar_strike';
    return pool[Math.floor(Math.random() * pool.length)];
  }

  return {
    WEAPONS,
    GRENADES,
    PICKUP_TYPES,
    CUSTOMIZATION_OPTIONS,
    DEFAULT_LOADOUT,
    MILITARY_RANKS,
    getPlayerRank,
    MILITARY_RANKS,
    getWeapon,
    getAllWeaponsList,
    getWeaponScope,
    getRandomLootWeaponId
  };
})();
