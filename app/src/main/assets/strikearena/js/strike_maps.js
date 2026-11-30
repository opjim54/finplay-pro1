/**
 * FinPlay Strike Arena — 7 Colorful Mini Militia (Doodle Army 2) Style Battle Maps (3600 x 1900)
 * Engineered with iconic Mini Militia aesthetics: bright layered skies, rolling parallax hills/skylines,
 * grass-capped dirt terrain, dark underground bunker cave zones, riveted steel catwalks, wooden crates,
 * sandbags, trees, torches, and rich weapon + grenade loot spawn points.
 * All platforms and walls remain 100% solid.
 */
window.StrikeMaps = (function () {
  'use strict';

  const MAPS = {
    jungle_battlefield: {
      id: 'jungle_battlefield',
      name: 'Outpost — Classic Valley',
      subtitle: 'Iconic Mini Militia bright sky, green hills, twin steel watchtowers & underground cave bunker',
      width: 3600,
      height: 1900,
      skyTop: '#2563EB',
      skyMid: '#38BDF8',
      skyBottom: '#DCFCE7',
      horizonColor: '#4ADE80',
      hillFar: '#34D399',
      hillNear: '#16A34A',
      platformFill: '#784826',
      platformBorder: '#22C55E',
      topCapColor: '#22C55E',
      steelFill: '#475569',
      steelBorder: '#94A3B8',
      accentColor: '#FACC15',
      ambientType: 'outpost',
      platformStyle: 'earth_steel',
      caveZones: [
        { x: 240, y: 1510, w: 580, h: 250 },
        { x: 1420, y: 1245, w: 760, h: 515 },
        { x: 2780, y: 1510, w: 580, h: 250 }
      ],
      props: [
        { type: 'tree', x: 180, y: 1760, s: 1.2 },
        { type: 'bush', x: 420, y: 1760, s: 1.0 },
        { type: 'crate', x: 640, y: 1480, s: 1.0 },
        { type: 'sandbag', x: 340, y: 1480, s: 1.0 },
        { type: 'tree', x: 960, y: 1760, s: 1.3 },
        { type: 'bush', x: 1200, y: 1510, s: 0.9 },
        { type: 'crate', x: 1520, y: 1210, s: 1.1 },
        { type: 'crate', x: 2040, y: 1210, s: 1.1 },
        { type: 'sandbag', x: 1640, y: 520, s: 1.0 },
        { type: 'sandbag', x: 1940, y: 520, s: 1.0 },
        { type: 'radar', x: 1800, y: 380, s: 1.0 },
        { type: 'tree', x: 2620, y: 1760, s: 1.25 },
        { type: 'bush', x: 3140, y: 1760, s: 1.0 },
        { type: 'sandbag', x: 3220, y: 1480, s: 1.0 },
        { type: 'crate', x: 2920, y: 1480, s: 1.0 },
        { type: 'torch', x: 1560, y: 1620, s: 1.0 },
        { type: 'torch', x: 2040, y: 1620, s: 1.0 },
        { type: 'crate', x: 660, y: 560, s: 0.95 },
        { type: 'crate', x: 2900, y: 560, s: 0.95 }
      ],
      platforms: [
        // Solid outer perimeter boundary walls
        { x: 0, y: 1760, w: 3600, h: 140, type: 'ground' },
        { x: 0, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 3530, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 0, y: 0, w: 3600, h: 70, type: 'ceiling' },

        // Tier 1: Lower Earth Bunkers & Solid Blast Walls
        { x: 240, y: 1480, w: 580, h: 46, type: 'earth' },
        { x: 520, y: 1526, w: 56, h: 145, type: 'wall' },
        { x: 1080, y: 1510, w: 520, h: 46, type: 'earth' },
        { x: 1760, y: 1540, w: 80, h: 220, type: 'wall' },
        { x: 2000, y: 1510, w: 520, h: 46, type: 'earth' },
        { x: 2780, y: 1480, w: 580, h: 46, type: 'earth' },
        { x: 3020, y: 1526, w: 56, h: 145, type: 'wall' },

        // Tier 2: Mid-Lower Tactical Steel Decks & Cover Blocks
        { x: 480, y: 1190, w: 660, h: 46, type: 'steel' },
        { x: 780, y: 1050, w: 58, h: 140, type: 'cover' },
        { x: 1420, y: 1210, w: 760, h: 50, type: 'earth' },
        { x: 1740, y: 1030, w: 120, h: 180, type: 'block' },
        { x: 2460, y: 1190, w: 660, h: 46, type: 'steel' },
        { x: 2760, y: 1050, w: 58, h: 140, type: 'cover' },

        // Tier 3: Upper Canopy Bridges & Watchtower Walls
        { x: 220, y: 880, w: 560, h: 44, type: 'steel' },
        { x: 460, y: 740, w: 52, h: 140, type: 'cover' },
        { x: 1020, y: 900, w: 620, h: 44, type: 'steel' },
        { x: 1960, y: 900, w: 620, h: 44, type: 'steel' },
        { x: 2820, y: 880, w: 560, h: 44, type: 'steel' },
        { x: 3088, y: 740, w: 52, h: 140, type: 'cover' },

        // Tier 4: High-Altitude Jetpack Sniper Nests
        { x: 580, y: 560, w: 560, h: 42, type: 'steel' },
        { x: 1480, y: 520, w: 640, h: 44, type: 'steel' },
        { x: 1770, y: 380, w: 60, h: 140, type: 'cover' },
        { x: 2460, y: 560, w: 560, h: 42, type: 'steel' }
      ],
      spawns: [
        { x: 360, y: 1410, team: 1 },
        { x: 3240, y: 1410, team: 2 },
        { x: 650, y: 1120, team: 1 },
        { x: 2950, y: 1120, team: 2 },
        { x: 400, y: 810, team: 1 },
        { x: 3200, y: 810, team: 2 }
      ],
      pickups: [
        { x: 1800, y: 460, type: 'WEAPON_CRATE', weaponId: 'hvy_rpg' },
        { x: 1800, y: 1150, type: 'SHIELD' },
        { x: 420, y: 1420, type: 'HEALTH' },
        { x: 3180, y: 1420, type: 'HEALTH' },
        { x: 860, y: 500, type: 'WEAPON_CRATE', weaponId: 'snp_bolt' },
        { x: 2740, y: 500, type: 'WEAPON_CRATE', weaponId: 'spc_flame' },
        { x: 1320, y: 840, type: 'WEAPON_CRATE', weaponId: 'smg_dual_uzi' },
        { x: 2280, y: 840, type: 'WEAPON_CRATE', weaponId: 'spc_saw_launcher' },
        { x: 680, y: 1700, type: 'GRENADE' },
        { x: 2920, y: 1700, type: 'GRENADE' },
        { x: 1580, y: 1700, type: 'WEAPON_CRATE', weaponId: 'hvy_minigun' },
        { x: 2040, y: 1700, type: 'AMMO' },
        { x: 1340, y: 1450, type: 'DAMAGE' },
        { x: 2260, y: 1450, type: 'SPEED' }
      ]
    },

    military_outpost: {
      id: 'military_outpost',
      name: 'High Tower — Sunset Skyscraper',
      subtitle: 'Golden sunset skyline, multi-floor riveted steel tower & helipad sniper decks',
      width: 3600,
      height: 1900,
      skyTop: '#1E3A8A',
      skyMid: '#EA580C',
      skyBottom: '#FDE047',
      horizonColor: '#FB923C',
      hillFar: '#431407',
      hillNear: '#1E293B',
      platformFill: '#334155',
      platformBorder: '#F59E0B',
      topCapColor: '#F59E0B',
      steelFill: '#475569',
      steelBorder: '#FBBF24',
      accentColor: '#38BDF8',
      ambientType: 'hightower',
      platformStyle: 'steel_girder',
      caveZones: [
        { x: 1380, y: 1128, w: 840, h: 632 },
        { x: 1200, y: 786, w: 1200, h: 300 }
      ],
      props: [
        { type: 'crate', x: 460, y: 1460, s: 1.0 },
        { type: 'sandbag', x: 760, y: 1460, s: 1.0 },
        { type: 'crate', x: 1540, y: 1500, s: 1.1 },
        { type: 'crate', x: 2040, y: 1500, s: 1.1 },
        { type: 'radar', x: 1020, y: 460, s: 1.1 },
        { type: 'radar', x: 2560, y: 460, s: 1.1 },
        { type: 'sandbag', x: 1460, y: 740, s: 1.0 },
        { type: 'sandbag', x: 2140, y: 740, s: 1.0 },
        { type: 'crate', x: 3040, y: 1460, s: 1.0 }
      ],
      platforms: [
        { x: 0, y: 1760, w: 3600, h: 140, type: 'ground' },
        { x: 0, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 3530, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 0, y: 0, w: 3600, h: 70, type: 'ceiling' },

        { x: 260, y: 1460, w: 680, h: 48, type: 'steel' },
        { x: 1380, y: 1500, w: 840, h: 48, type: 'steel' },
        { x: 2660, y: 1460, w: 680, h: 48, type: 'steel' },
        { x: 1760, y: 1300, w: 80, h: 200, type: 'wall' },

        { x: 560, y: 1140, w: 640, h: 46, type: 'steel' },
        { x: 1140, y: 1000, w: 60, h: 186, type: 'wall' },
        { x: 1460, y: 1080, w: 680, h: 48, type: 'steel' },
        { x: 2400, y: 1000, w: 60, h: 186, type: 'wall' },
        { x: 2400, y: 1140, w: 640, h: 46, type: 'steel' },

        { x: 260, y: 800, w: 600, h: 44, type: 'steel' },
        { x: 1200, y: 740, w: 1200, h: 46, type: 'steel' },
        { x: 1760, y: 580, w: 80, h: 160, type: 'cover' },
        { x: 2740, y: 800, w: 600, h: 44, type: 'steel' },

        { x: 760, y: 460, w: 580, h: 42, type: 'steel' },
        { x: 2260, y: 460, w: 580, h: 42, type: 'steel' }
      ],
      spawns: [
        { x: 420, y: 1390, team: 1 },
        { x: 3180, y: 1390, team: 2 },
        { x: 800, y: 1070, team: 1 },
        { x: 2800, y: 1070, team: 2 },
        { x: 500, y: 730, team: 1 },
        { x: 3100, y: 730, team: 2 }
      ],
      pickups: [
        { x: 1800, y: 680, type: 'WEAPON_CRATE', weaponId: 'hvy_lmg' },
        { x: 1800, y: 1020, type: 'SHIELD' },
        { x: 580, y: 1400, type: 'HEALTH' },
        { x: 3020, y: 1400, type: 'HEALTH' },
        { x: 1050, y: 400, type: 'WEAPON_CRATE', weaponId: 'snp_barrett' },
        { x: 2550, y: 400, type: 'WEAPON_CRATE', weaponId: 'hvy_rpg' },
        { x: 880, y: 1080, type: 'AMMO' },
        { x: 2720, y: 1080, type: 'GRENADE' },
        { x: 1580, y: 1440, type: 'GRENADE' },
        { x: 2020, y: 1440, type: 'WEAPON_CRATE', weaponId: 'ar_scar' },
        { x: 1800, y: 1700, type: 'SPEED' }
      ]
    },

    desert_base: {
      id: 'desert_base',
      name: 'So Long — Desert Canyon',
      subtitle: 'Sun-baked sandstone cliffs, oasis palms, sandbag bunkers & long sniper bridges',
      width: 3600,
      height: 1900,
      skyTop: '#0284C7',
      skyMid: '#38BDF8',
      skyBottom: '#FEF08A',
      horizonColor: '#F59E0B',
      hillFar: '#F59E0B',
      hillNear: '#C2410C',
      platformFill: '#B45309',
      platformBorder: '#FCD34D',
      topCapColor: '#FDE047',
      steelFill: '#78350F',
      steelBorder: '#F59E0B',
      accentColor: '#FDE047',
      ambientType: 'desert',
      platformStyle: 'sandstone',
      caveZones: [
        { x: 1260, y: 1450, w: 1080, h: 310 }
      ],
      props: [
        { type: 'palm', x: 200, y: 1760, s: 1.2 },
        { type: 'palm', x: 1080, y: 1760, s: 1.1 },
        { type: 'palm', x: 2520, y: 1760, s: 1.15 },
        { type: 'palm', x: 3360, y: 1760, s: 1.2 },
        { type: 'sandbag', x: 380, y: 1470, s: 1.0 },
        { type: 'crate', x: 640, y: 1470, s: 1.0 },
        { type: 'sandbag', x: 1620, y: 1060, s: 1.0 },
        { type: 'crate', x: 1960, y: 1060, s: 1.0 },
        { type: 'sandbag', x: 3180, y: 1470, s: 1.0 },
        { type: 'torch', x: 1480, y: 1620, s: 1.0 },
        { type: 'torch', x: 2120, y: 1620, s: 1.0 }
      ],
      platforms: [
        { x: 0, y: 1760, w: 3600, h: 140, type: 'ground' },
        { x: 0, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 3530, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 0, y: 0, w: 3600, h: 70, type: 'ceiling' },

        { x: 240, y: 1470, w: 640, h: 48, type: 'platform' },
        { x: 1260, y: 1400, w: 1080, h: 50, type: 'platform' },
        { x: 2720, y: 1470, w: 640, h: 48, type: 'platform' },

        { x: 420, y: 1120, w: 660, h: 46, type: 'platform' },
        { x: 1020, y: 970, w: 60, h: 150, type: 'wall' },
        { x: 1520, y: 1060, w: 560, h: 48, type: 'platform' },
        { x: 2520, y: 970, w: 60, h: 150, type: 'wall' },
        { x: 2520, y: 1120, w: 660, h: 46, type: 'platform' },

        { x: 840, y: 760, w: 640, h: 44, type: 'steel' },
        { x: 2120, y: 760, w: 640, h: 44, type: 'steel' },
        { x: 1500, y: 500, w: 600, h: 42, type: 'steel' }
      ],
      spawns: [
        { x: 420, y: 1400, team: 1 },
        { x: 3180, y: 1400, team: 2 },
        { x: 660, y: 1050, team: 1 },
        { x: 2940, y: 1050, team: 2 },
        { x: 1100, y: 690, team: 1 },
        { x: 2500, y: 690, team: 2 }
      ],
      pickups: [
        { x: 1800, y: 440, type: 'WEAPON_CRATE', weaponId: 'snp_dragunov' },
        { x: 1800, y: 1340, type: 'DAMAGE' },
        { x: 540, y: 1410, type: 'HEALTH' },
        { x: 3060, y: 1410, type: 'HEALTH' },
        { x: 1160, y: 700, type: 'AMMO' },
        { x: 2440, y: 700, type: 'SHIELD' },
        { x: 1480, y: 1700, type: 'GRENADE' },
        { x: 2120, y: 1700, type: 'GRENADE' },
        { x: 1800, y: 1700, type: 'WEAPON_CRATE', weaponId: 'hvy_grenade_launcher' },
        { x: 740, y: 1060, type: 'WEAPON_CRATE', weaponId: 'ar_heavy' },
        { x: 2860, y: 1060, type: 'WEAPON_CRATE', weaponId: 'pistol_desert' }
      ]
    },

    snow_battlefield: {
      id: 'snow_battlefield',
      name: 'Snow Blind — Alpine Base',
      subtitle: 'Crisp blue alpine peaks, snowdrifts, frosty pines & glacier radar outpost',
      width: 3600,
      height: 1900,
      skyTop: '#0284C7',
      skyMid: '#7DD3FC',
      skyBottom: '#F0F9FF',
      horizonColor: '#BAE6FD',
      hillFar: '#93C5FD',
      hillNear: '#E0F2FE',
      platformFill: '#3B82F6',
      platformBorder: '#FFFFFF',
      topCapColor: '#F8FAFC',
      steelFill: '#1E3A8A',
      steelBorder: '#BAE6FD',
      accentColor: '#38BDF8',
      ambientType: 'snow',
      platformStyle: 'snow_ice',
      caveZones: [
        { x: 1360, y: 1466, w: 880, h: 294 }
      ],
      props: [
        { type: 'pine', x: 220, y: 1760, s: 1.3 },
        { type: 'pine', x: 1120, y: 1760, s: 1.2 },
        { type: 'pine', x: 2480, y: 1760, s: 1.2 },
        { type: 'pine', x: 3360, y: 1760, s: 1.3 },
        { type: 'crate', x: 480, y: 1480, s: 1.0 },
        { type: 'crate', x: 3120, y: 1480, s: 1.0 },
        { type: 'radar', x: 1800, y: 760, s: 1.15 },
        { type: 'sandbag', x: 1520, y: 760, s: 1.0 },
        { type: 'sandbag', x: 2080, y: 760, s: 1.0 }
      ],
      platforms: [
        { x: 0, y: 1760, w: 3600, h: 140, type: 'ground' },
        { x: 0, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 3530, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 0, y: 0, w: 3600, h: 70, type: 'ceiling' },

        { x: 260, y: 1480, w: 700, h: 46, type: 'platform' },
        { x: 1360, y: 1420, w: 880, h: 46, type: 'platform' },
        { x: 2640, y: 1480, w: 700, h: 46, type: 'platform' },

        { x: 560, y: 1140, w: 680, h: 46, type: 'platform' },
        { x: 1520, y: 1080, w: 560, h: 46, type: 'platform' },
        { x: 2360, y: 1140, w: 680, h: 46, type: 'platform' },

        { x: 260, y: 780, w: 620, h: 44, type: 'steel' },
        { x: 1300, y: 760, w: 1000, h: 46, type: 'steel' },
        { x: 2720, y: 780, w: 620, h: 44, type: 'steel' }
      ],
      spawns: [
        { x: 450, y: 1410, team: 1 },
        { x: 3150, y: 1410, team: 2 },
        { x: 820, y: 1070, team: 1 },
        { x: 2780, y: 1070, team: 2 },
        { x: 520, y: 710, team: 1 },
        { x: 3080, y: 710, team: 2 }
      ],
      pickups: [
        { x: 1800, y: 700, type: 'WEAPON_CRATE', weaponId: 'hvy_railgun' },
        { x: 1800, y: 1360, type: 'SHIELD' },
        { x: 600, y: 1420, type: 'HEALTH' },
        { x: 3000, y: 1420, type: 'HEALTH' },
        { x: 900, y: 1080, type: 'AMMO' },
        { x: 2700, y: 1080, type: 'GRENADE' },
        { x: 580, y: 720, type: 'WEAPON_CRATE', weaponId: 'snp_scout' },
        { x: 3020, y: 720, type: 'WEAPON_CRATE', weaponId: 'ar_carbine' },
        { x: 1800, y: 1700, type: 'GRENADE' }
      ]
    },

    underground_cave: {
      id: 'underground_cave',
      name: 'Catacombs — Torch Vaults',
      subtitle: 'Iconic Mini Militia cavern brickwork, flickering wall torches & glowing amethyst chambers',
      width: 3600,
      height: 1900,
      skyTop: '#1E1B4B',
      skyMid: '#3B0764',
      skyBottom: '#581C87',
      horizonColor: '#C084FC',
      hillFar: '#312E81',
      hillNear: '#1E1B4B',
      platformFill: '#57534E',
      platformBorder: '#A8A29E',
      topCapColor: '#84CC16',
      steelFill: '#44403C',
      steelBorder: '#F59E0B',
      accentColor: '#F59E0B',
      ambientType: 'cave',
      platformStyle: 'stone_brick',
      caveZones: [
        { x: 70, y: 85, w: 3460, h: 1675 }
      ],
      props: [
        { type: 'torch', x: 420, y: 1380, s: 1.1 },
        { type: 'torch', x: 1280, y: 1380, s: 1.1 },
        { type: 'torch', x: 2320, y: 1380, s: 1.1 },
        { type: 'torch', x: 3180, y: 1380, s: 1.1 },
        { type: 'torch', x: 920, y: 1050, s: 1.1 },
        { type: 'torch', x: 2680, y: 1050, s: 1.1 },
        { type: 'torch', x: 1520, y: 580, s: 1.1 },
        { type: 'torch', x: 2080, y: 580, s: 1.1 },
        { type: 'crystal', x: 1620, y: 1760, s: 1.3 },
        { type: 'crystal', x: 1980, y: 1760, s: 1.3 },
        { type: 'crate', x: 640, y: 1490, s: 1.0 },
        { type: 'crate', x: 2940, y: 1490, s: 1.0 }
      ],
      platforms: [
        { x: 0, y: 1760, w: 3600, h: 140, type: 'ground' },
        { x: 0, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 3530, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 0, y: 0, w: 3600, h: 85, type: 'ceiling' },

        { x: 240, y: 1490, w: 620, h: 46, type: 'platform' },
        { x: 1120, y: 1490, w: 540, h: 46, type: 'platform' },
        { x: 1940, y: 1490, w: 540, h: 46, type: 'platform' },
        { x: 2740, y: 1490, w: 620, h: 46, type: 'platform' },

        { x: 580, y: 1170, w: 740, h: 46, type: 'platform' },
        { x: 1700, y: 980, w: 200, h: 320, type: 'block' },
        { x: 2280, y: 1170, w: 740, h: 46, type: 'platform' },

        { x: 300, y: 820, w: 660, h: 44, type: 'platform' },
        { x: 1260, y: 700, w: 1080, h: 46, type: 'platform' },
        { x: 2640, y: 820, w: 660, h: 44, type: 'platform' }
      ],
      spawns: [
        { x: 420, y: 1420, team: 1 },
        { x: 3180, y: 1420, team: 2 },
        { x: 880, y: 1100, team: 1 },
        { x: 2720, y: 1100, team: 2 },
        { x: 560, y: 750, team: 1 },
        { x: 3040, y: 750, team: 2 }
      ],
      pickups: [
        { x: 1800, y: 640, type: 'WEAPON_CRATE', weaponId: 'spc_flame' },
        { x: 960, y: 1110, type: 'WEAPON_CRATE', weaponId: 'sg_double' },
        { x: 2640, y: 1110, type: 'WEAPON_CRATE', weaponId: 'spc_saw_launcher' },
        { x: 500, y: 1430, type: 'HEALTH' },
        { x: 3100, y: 1430, type: 'HEALTH' },
        { x: 1380, y: 1430, type: 'GRENADE' },
        { x: 2220, y: 1430, type: 'GRENADE' },
        { x: 1800, y: 1700, type: 'DAMAGE' }
      ]
    },

    industrial_city: {
      id: 'industrial_city',
      name: 'Bootcamp — Cargo Foundry',
      subtitle: 'Colorful shipping containers, yellow gantry cranes & hazard-striped tactical catwalks',
      width: 3600,
      height: 1900,
      skyTop: '#0369A1',
      skyMid: '#38BDF8',
      skyBottom: '#FEF3C7',
      horizonColor: '#F97316',
      hillFar: '#475569',
      hillNear: '#334155',
      platformFill: '#334155',
      platformBorder: '#F59E0B',
      topCapColor: '#FACC15',
      steelFill: '#475569',
      steelBorder: '#FB923C',
      accentColor: '#F97316',
      ambientType: 'foundry',
      platformStyle: 'hazard_steel',
      caveZones: [],
      props: [
        { type: 'container', x: 520, y: 1760, color: '#DC2626', s: 1.0 },
        { type: 'container', x: 1800, y: 1760, color: '#2563EB', s: 1.0 },
        { type: 'container', x: 3060, y: 1760, color: '#16A34A', s: 1.0 },
        { type: 'crate', x: 880, y: 1130, s: 1.0 },
        { type: 'crate', x: 2720, y: 1130, s: 1.0 },
        { type: 'sandbag', x: 1560, y: 740, s: 1.0 },
        { type: 'sandbag', x: 2040, y: 740, s: 1.0 },
        { type: 'radar', x: 640, y: 780, s: 1.0 }
      ],
      platforms: [
        { x: 0, y: 1760, w: 3600, h: 140, type: 'ground' },
        { x: 0, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 3530, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 0, y: 0, w: 3600, h: 70, type: 'ceiling' },

        { x: 280, y: 1460, w: 660, h: 48, type: 'steel' },
        { x: 1420, y: 1460, w: 760, h: 48, type: 'steel' },
        { x: 2660, y: 1460, w: 660, h: 48, type: 'steel' },

        { x: 720, y: 1130, w: 660, h: 46, type: 'steel' },
        { x: 2220, y: 1130, w: 660, h: 46, type: 'steel' },

        { x: 320, y: 780, w: 680, h: 44, type: 'steel' },
        { x: 1360, y: 740, w: 880, h: 46, type: 'steel' },
        { x: 2600, y: 780, w: 680, h: 44, type: 'steel' }
      ],
      spawns: [
        { x: 480, y: 1390, team: 1 },
        { x: 3120, y: 1390, team: 2 },
        { x: 960, y: 1060, team: 1 },
        { x: 2640, y: 1060, team: 2 },
        { x: 600, y: 710, team: 1 },
        { x: 3000, y: 710, team: 2 }
      ],
      pickups: [
        { x: 1800, y: 680, type: 'WEAPON_CRATE', weaponId: 'hvy_rpg' },
        { x: 1800, y: 1400, type: 'SHIELD' },
        { x: 600, y: 1400, type: 'HEALTH' },
        { x: 3000, y: 1400, type: 'HEALTH' },
        { x: 1050, y: 1070, type: 'WEAPON_CRATE', weaponId: 'hvy_minigun' },
        { x: 2550, y: 1070, type: 'GRENADE' },
        { x: 1800, y: 1700, type: 'AMMO' },
        { x: 640, y: 720, type: 'GRENADE' }
      ]
    },

    futuristic_arena: {
      id: 'futuristic_arena',
      name: 'Orbital — Neon Station',
      subtitle: 'Vibrant cosmic nebula, glowing ringed planet, cyan titanium decks & energy weapons',
      width: 3600,
      height: 1900,
      skyTop: '#0F172A',
      skyMid: '#312E81',
      skyBottom: '#0D9488',
      horizonColor: '#2DD4BF',
      hillFar: '#1E1B4B',
      hillNear: '#0F172A',
      platformFill: '#1E293B',
      platformBorder: '#2DD4BF',
      topCapColor: '#38BDF8',
      steelFill: '#0F172A',
      steelBorder: '#00F5D4',
      accentColor: '#38BDF8',
      ambientType: 'orbital',
      platformStyle: 'cyber_deck',
      caveZones: [],
      props: [
        { type: 'crystal', x: 620, y: 1480, s: 1.0 },
        { type: 'crystal', x: 2980, y: 1480, s: 1.0 },
        { type: 'radar', x: 1800, y: 680, s: 1.2 },
        { type: 'crate', x: 1560, y: 1500, s: 1.0 },
        { type: 'crate', x: 2040, y: 1500, s: 1.0 }
      ],
      platforms: [
        { x: 0, y: 1760, w: 3600, h: 140, type: 'ground' },
        { x: 0, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 3530, y: 0, w: 70, h: 1900, type: 'wall' },
        { x: 0, y: 0, w: 3600, h: 70, type: 'ceiling' },

        { x: 300, y: 1480, w: 660, h: 44, type: 'steel' },
        { x: 1420, y: 1500, w: 760, h: 44, type: 'steel' },
        { x: 2640, y: 1480, w: 660, h: 44, type: 'steel' },

        { x: 680, y: 1140, w: 660, h: 44, type: 'steel' },
        { x: 1560, y: 1020, w: 480, h: 44, type: 'steel' },
        { x: 2260, y: 1140, w: 660, h: 44, type: 'steel' },

        { x: 280, y: 760, w: 640, h: 42, type: 'steel' },
        { x: 1260, y: 680, w: 1080, h: 44, type: 'steel' },
        { x: 2680, y: 760, w: 640, h: 42, type: 'steel' }
      ],
      spawns: [
        { x: 480, y: 1410, team: 1 },
        { x: 3120, y: 1410, team: 2 },
        { x: 960, y: 1070, team: 1 },
        { x: 2640, y: 1070, team: 2 },
        { x: 540, y: 690, team: 1 },
        { x: 3060, y: 690, team: 2 }
      ],
      pickups: [
        { x: 1800, y: 620, type: 'WEAPON_CRATE', weaponId: 'hvy_railgun' },
        { x: 1800, y: 960, type: 'WEAPON_CRATE', weaponId: 'spc_tesla' },
        { x: 1800, y: 1440, type: 'SPEED' },
        { x: 600, y: 1420, type: 'HEALTH' },
        { x: 3000, y: 1420, type: 'HEALTH' },
        { x: 1000, y: 1080, type: 'SHIELD' },
        { x: 2600, y: 1080, type: 'DAMAGE' },
        { x: 540, y: 700, type: 'GRENADE' },
        { x: 3060, y: 700, type: 'GRENADE' }
      ]
    }
  };

  function getMap(id) {
    return MAPS[id] || MAPS.jungle_battlefield;
  }

  function getAllMaps() {
    return Object.values(MAPS);
  }

  return {
    MAPS,
    getMap,
    getAllMaps
  };
})();
