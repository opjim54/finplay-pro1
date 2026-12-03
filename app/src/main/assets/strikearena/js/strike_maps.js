/**
 * FynPlay Strike Arena — 7 Multi-Tier Tactical Maps
 * Covers all 7 ambient themes ('outpost', 'hightower', 'desert', 'snow', 'cave', 'foundry', 'orbital')
 * and platform styles ('earth_steel', 'hazard_steel', 'sandstone', 'snow_ice', 'stone_brick', 'steel_girder', 'cyber_deck').
 */
window.StrikeMaps = (function () {
  'use strict';

  function perimeter(w, h) {
    return [
      { x: 0, y: 0, w: w, h: 70, type: 'ceiling' },
      { x: 0, y: h - 140, w: w, h: 140, type: 'ground' },
      { x: 0, y: 0, w: 70, h: h, type: 'wall' },
      { x: w - 70, y: 0, w: 70, h: h, type: 'wall' }
    ];
  }

  const MAPS = {
    jungle_battlefield: {
      id: 'jungle_battlefield',
      name: 'Outpost — Classic Valley',
      width: 3600,
      height: 1900,
      ambientType: 'outpost',
      platformStyle: 'earth_steel',
      skyTop: '#0EA5E9',
      skyMid: '#7DD3FC',
      skyBottom: '#DCFCE7',
      hillFar: '#34D399',
      hillNear: '#15803D',
      horizonColor: '#22C55E',
      platformFill: '#784826',
      steelFill: '#475569',
      steelBorder: 'rgba(148, 163, 184, 0.50)',
      topCapColor: '#22C55E',
      accentColor: '#22C55E',
      caveZones: [
        { x: 1120, y: 1240, w: 1360, h: 520 },
        { x: 260, y: 1420, w: 580, h: 340 }
      ],
      platforms: perimeter(3600, 1900).concat([
        // Left & right elevated outposts
        { x: 200, y: 1280, w: 520, h: 48, type: 'earth' },
        { x: 2880, y: 1280, w: 520, h: 48, type: 'earth' },
        { x: 420, y: 860, w: 460, h: 36, type: 'steel' },
        { x: 2720, y: 860, w: 460, h: 36, type: 'steel' },
        // Center two-tier bunker bridge & tower
        { x: 1120, y: 1240, w: 520, h: 46, type: 'earth' },
        { x: 1960, y: 1240, w: 520, h: 46, type: 'earth' },
        { x: 1420, y: 920, w: 760, h: 38, type: 'steel' },
        { x: 1620, y: 580, w: 360, h: 32, type: 'steel' },
        // Tactical cover blocks & catwalks
        { x: 960, y: 1480, w: 140, h: 40, type: 'cover' },
        { x: 2500, y: 1480, w: 140, h: 40, type: 'cover' },
        { x: 1020, y: 740, w: 260, h: 30, type: 'earth' },
        { x: 2320, y: 740, w: 260, h: 30, type: 'earth' },
        { x: 1730, y: 1460, w: 140, h: 120, type: 'block' }
      ]),
      props: [
        { type: 'tree', x: 320, y: 1760, s: 1.1 },
        { type: 'bush', x: 460, y: 1280, s: 1.0 },
        { type: 'crate', x: 340, y: 1280, s: 1.0 },
        { type: 'sandbag', x: 630, y: 860, s: 1.0 },
        { type: 'radar', x: 1800, y: 580, s: 1.0 },
        { type: 'crate', x: 1760, y: 920, s: 1.0 },
        { type: 'torch', x: 1320, y: 1760, s: 1.0 },
        { type: 'torch', x: 2280, y: 1760, s: 1.0 },
        { type: 'tree', x: 3250, y: 1760, s: 1.15 },
        { type: 'sandbag', x: 2980, y: 1280, s: 1.0 },
        { type: 'bush', x: 2440, y: 740, s: 0.9 }
      ],
      spawns: [
        { x: 280, y: 1680 },
        { x: 3320, y: 1680 },
        { x: 560, y: 790 },
        { x: 3040, y: 790 },
        { x: 1800, y: 850 },
        { x: 1800, y: 1680 }
      ],
      pickups: [
        { x: 1800, y: 530, type: 'WEAPON_CRATE', weaponId: 'snp_barrett' },
        { x: 1800, y: 870, type: 'SHIELD' },
        { x: 460, y: 1230, type: 'HEALTH' },
        { x: 3140, y: 1230, type: 'HEALTH' },
        { x: 1150, y: 690, type: 'AMMO' },
        { x: 2450, y: 690, type: 'GRENADE' },
        { x: 1360, y: 1700, type: 'WEAPON_CRATE', weaponId: 'hvy_rpg' },
        { x: 2240, y: 1700, type: 'DAMAGE' }
      ]
    },

    high_tower: {
      id: 'high_tower',
      name: 'High Tower — Rooftop Vertical',
      width: 3200,
      height: 2200,
      ambientType: 'hightower',
      platformStyle: 'hazard_steel',
      skyTop: '#7C2D12',
      skyMid: '#EA580C',
      skyBottom: '#FDE047',
      hillFar: '#431407',
      hillNear: '#1E293B',
      horizonColor: '#F97316',
      platformFill: '#334155',
      steelFill: '#475569',
      steelBorder: 'rgba(250, 204, 21, 0.45)',
      topCapColor: '#FACC15',
      accentColor: '#FACC15',
      caveZones: [
        { x: 1080, y: 1460, w: 1040, h: 600 }
      ],
      platforms: perimeter(3200, 2200).concat([
        { x: 300, y: 1720, w: 540, h: 36, type: 'steel' },
        { x: 2360, y: 1720, w: 540, h: 36, type: 'steel' },
        { x: 960, y: 1460, w: 1280, h: 40, type: 'steel' },
        { x: 360, y: 1180, w: 500, h: 34, type: 'steel' },
        { x: 2340, y: 1180, w: 500, h: 34, type: 'steel' },
        { x: 1160, y: 920, w: 880, h: 36, type: 'steel' },
        { x: 520, y: 640, w: 460, h: 32, type: 'steel' },
        { x: 2220, y: 640, w: 460, h: 32, type: 'steel' },
        { x: 1320, y: 420, w: 560, h: 32, type: 'steel' }
      ]),
      props: [
        { type: 'radar', x: 1600, y: 420, s: 1.0 },
        { type: 'crate', x: 1360, y: 920, s: 1.0 },
        { type: 'crate', x: 1840, y: 920, s: 1.0 },
        { type: 'container', x: 520, y: 1720, s: 0.9, color: '#EA580C' },
        { type: 'container', x: 2640, y: 1720, s: 0.9, color: '#0284C7' }
      ],
      spawns: [
        { x: 320, y: 1980 },
        { x: 2880, y: 1980 },
        { x: 560, y: 1120 },
        { x: 2640, y: 1120 },
        { x: 1600, y: 860 },
        { x: 1600, y: 360 }
      ],
      pickups: [
        { x: 1600, y: 370, type: 'WEAPON_CRATE', weaponId: 'hvy_minigun' },
        { x: 1600, y: 870, type: 'SHIELD' },
        { x: 600, y: 1130, type: 'HEALTH' },
        { x: 2600, y: 1130, type: 'HEALTH' },
        { x: 740, y: 590, type: 'SPEED' },
        { x: 2460, y: 590, type: 'GRENADE' }
      ]
    },

    desert_canyon: {
      id: 'desert_canyon',
      name: 'So Long — Desert Canyon',
      width: 3800,
      height: 1860,
      ambientType: 'desert',
      platformStyle: 'sandstone',
      skyTop: '#0284C7',
      skyMid: '#FDBA74',
      skyBottom: '#FEF3C7',
      hillFar: '#D97706',
      hillNear: '#B45309',
      horizonColor: '#F59E0B',
      platformFill: '#9A3412',
      steelFill: '#57534E',
      steelBorder: 'rgba(254, 215, 170, 0.40)',
      topCapColor: '#F59E0B',
      accentColor: '#F59E0B',
      caveZones: [
        { x: 1460, y: 1320, w: 880, h: 400 }
      ],
      platforms: perimeter(3800, 1860).concat([
        { x: 280, y: 1340, w: 560, h: 46, type: 'earth' },
        { x: 2960, y: 1340, w: 560, h: 46, type: 'earth' },
        { x: 1160, y: 1320, w: 1480, h: 46, type: 'earth' },
        { x: 760, y: 980, w: 520, h: 38, type: 'steel' },
        { x: 2520, y: 980, w: 520, h: 38, type: 'steel' },
        { x: 1540, y: 740, w: 720, h: 36, type: 'earth' },
        { x: 460, y: 660, w: 360, h: 32, type: 'earth' },
        { x: 2980, y: 660, w: 360, h: 32, type: 'earth' }
      ]),
      props: [
        { type: 'palm', x: 340, y: 1720, s: 1.1 },
        { type: 'palm', x: 3460, y: 1720, s: 1.1 },
        { type: 'sandbag', x: 540, y: 1340, s: 1.0 },
        { type: 'sandbag', x: 3220, y: 1340, s: 1.0 },
        { type: 'crate', x: 1900, y: 740, s: 1.0 },
        { type: 'torch', x: 1620, y: 1720, s: 1.0 },
        { type: 'torch', x: 2180, y: 1720, s: 1.0 }
      ],
      spawns: [
        { x: 260, y: 1640 },
        { x: 3540, y: 1640 },
        { x: 1020, y: 920 },
        { x: 2780, y: 920 },
        { x: 1900, y: 680 },
        { x: 1900, y: 1640 }
      ],
      pickups: [
        { x: 1900, y: 690, type: 'WEAPON_CRATE', weaponId: 'snp_dragunov' },
        { x: 1020, y: 930, type: 'AMMO' },
        { x: 2780, y: 930, type: 'AMMO' },
        { x: 560, y: 1290, type: 'HEALTH' },
        { x: 3240, y: 1290, type: 'HEALTH' },
        { x: 1900, y: 1270, type: 'SHIELD' }
      ]
    },

    snow_blind: {
      id: 'snow_blind',
      name: 'Snow Blind — Alpine Ridge',
      width: 3600,
      height: 1900,
      ambientType: 'snow',
      platformStyle: 'snow_ice',
      skyTop: '#1E3A8A',
      skyMid: '#60A5FA',
      skyBottom: '#E0F2FE',
      hillFar: '#94A3B8',
      hillNear: '#475569',
      horizonColor: '#BAE6FD',
      platformFill: '#3B526B',
      steelFill: '#64748B',
      steelBorder: 'rgba(224, 242, 254, 0.55)',
      topCapColor: '#F8FAFC',
      accentColor: '#38BDF8',
      caveZones: [
        { x: 1320, y: 1300, w: 960, h: 460 }
      ],
      platforms: perimeter(3600, 1900).concat([
        { x: 240, y: 1360, w: 540, h: 46, type: 'earth' },
        { x: 2820, y: 1360, w: 540, h: 46, type: 'earth' },
        { x: 1200, y: 1300, w: 1200, h: 46, type: 'earth' },
        { x: 640, y: 980, w: 520, h: 38, type: 'earth' },
        { x: 2440, y: 980, w: 520, h: 38, type: 'earth' },
        { x: 1460, y: 680, w: 680, h: 36, type: 'steel' },
        { x: 360, y: 640, w: 420, h: 32, type: 'earth' },
        { x: 2820, y: 640, w: 420, h: 32, type: 'earth' }
      ]),
      props: [
        { type: 'pine', x: 360, y: 1760, s: 1.1 },
        { type: 'pine', x: 3240, y: 1760, s: 1.1 },
        { type: 'pine', x: 860, y: 980, s: 0.9 },
        { type: 'pine', x: 2740, y: 980, s: 0.9 },
        { type: 'crate', x: 1780, y: 680, s: 1.0 },
        { type: 'radar', x: 1560, y: 680, s: 0.95 }
      ],
      spawns: [
        { x: 280, y: 1680 },
        { x: 3320, y: 1680 },
        { x: 860, y: 920 },
        { x: 2740, y: 920 },
        { x: 1800, y: 620 },
        { x: 1800, y: 1680 }
      ],
      pickups: [
        { x: 1800, y: 630, type: 'WEAPON_CRATE', weaponId: 'snp_bolt' },
        { x: 520, y: 1310, type: 'SHIELD' },
        { x: 3080, y: 1310, type: 'HEALTH' },
        { x: 1800, y: 1250, type: 'DAMAGE' },
        { x: 560, y: 590, type: 'GRENADE' },
        { x: 3040, y: 590, type: 'SPEED' }
      ]
    },

    catacombs_cave: {
      id: 'catacombs_cave',
      name: 'Catacombs — Subterranean Vault',
      width: 3500,
      height: 1920,
      ambientType: 'cave',
      platformStyle: 'stone_brick',
      skyTop: '#0F172A',
      skyMid: '#1E1B4B',
      skyBottom: '#312E81',
      hillFar: '#1E1B4B',
      hillNear: '#0F172A',
      horizonColor: '#F59E0B',
      platformFill: '#44403C',
      steelFill: '#334155',
      steelBorder: 'rgba(251, 146, 60, 0.35)',
      topCapColor: '#A8A29E',
      accentColor: '#FB923C',
      caveZones: [
        { x: 70, y: 70, w: 3360, h: 1710 }
      ],
      platforms: perimeter(3500, 1920).concat([
        { x: 240, y: 1360, w: 620, h: 46, type: 'earth' },
        { x: 2640, y: 1360, w: 620, h: 46, type: 'earth' },
        { x: 1120, y: 1240, w: 1260, h: 46, type: 'earth' },
        { x: 460, y: 920, w: 640, h: 40, type: 'earth' },
        { x: 2400, y: 920, w: 640, h: 40, type: 'earth' },
        { x: 1380, y: 660, w: 740, h: 38, type: 'steel' },
        { x: 1680, y: 1460, w: 140, h: 120, type: 'block' }
      ]),
      props: [
        { type: 'torch', x: 340, y: 1360, s: 1.0 },
        { type: 'torch', x: 3160, y: 1360, s: 1.0 },
        { type: 'torch', x: 1260, y: 1240, s: 1.0 },
        { type: 'torch', x: 2240, y: 1240, s: 1.0 },
        { type: 'crystal', x: 780, y: 920, s: 1.0 },
        { type: 'crystal', x: 2720, y: 920, s: 1.0 },
        { type: 'crate', x: 1750, y: 660, s: 1.0 }
      ],
      spawns: [
        { x: 280, y: 1700 },
        { x: 3220, y: 1700 },
        { x: 740, y: 860 },
        { x: 2760, y: 860 },
        { x: 1750, y: 600 },
        { x: 1750, y: 1700 }
      ],
      pickups: [
        { x: 1750, y: 610, type: 'WEAPON_CRATE', weaponId: 'spc_saw_launcher' },
        { x: 1750, y: 1190, type: 'SHIELD' },
        { x: 540, y: 1310, type: 'HEALTH' },
        { x: 2960, y: 1310, type: 'HEALTH' },
        { x: 800, y: 870, type: 'AMMO' },
        { x: 2700, y: 870, type: 'GRENADE' }
      ]
    },

    bootcamp_foundry: {
      id: 'bootcamp_foundry',
      name: 'Bootcamp — Cargo Foundry',
      width: 3600,
      height: 1900,
      ambientType: 'foundry',
      platformStyle: 'steel_girder',
      skyTop: '#1E293B',
      skyMid: '#475569',
      skyBottom: '#CBD5E1',
      hillFar: '#334155',
      hillNear: '#1E293B',
      horizonColor: '#F59E0B',
      platformFill: '#334155',
      steelFill: '#475569',
      steelBorder: 'rgba(250, 204, 21, 0.45)',
      topCapColor: '#FACC15',
      accentColor: '#FACC15',
      caveZones: [
        { x: 960, y: 1320, w: 1680, h: 440 }
      ],
      platforms: perimeter(3600, 1900).concat([
        { x: 260, y: 1340, w: 580, h: 42, type: 'steel' },
        { x: 2760, y: 1340, w: 580, h: 42, type: 'steel' },
        { x: 1160, y: 1320, w: 1280, h: 42, type: 'steel' },
        { x: 640, y: 960, w: 580, h: 36, type: 'steel' },
        { x: 2380, y: 960, w: 580, h: 36, type: 'steel' },
        { x: 1460, y: 700, w: 680, h: 36, type: 'steel' },
        { x: 940, y: 1520, w: 150, h: 100, type: 'cover' },
        { x: 2510, y: 1520, w: 150, h: 100, type: 'cover' }
      ]),
      props: [
        { type: 'container', x: 520, y: 1760, s: 1.0, color: '#0284C7' },
        { type: 'container', x: 3080, y: 1760, s: 1.0, color: '#DC2626' },
        { type: 'container', x: 1800, y: 1760, s: 1.0, color: '#D97706' },
        { type: 'crate', x: 920, y: 960, s: 1.0 },
        { type: 'crate', x: 2680, y: 960, s: 1.0 },
        { type: 'radar', x: 1800, y: 700, s: 1.0 }
      ],
      spawns: [
        { x: 280, y: 1680 },
        { x: 3320, y: 1680 },
        { x: 920, y: 900 },
        { x: 2680, y: 900 },
        { x: 1800, y: 640 },
        { x: 1800, y: 1260 }
      ],
      pickups: [
        { x: 1800, y: 650, type: 'WEAPON_CRATE', weaponId: 'hvy_grenade_launcher' },
        { x: 1800, y: 1270, type: 'DAMAGE' },
        { x: 520, y: 1290, type: 'HEALTH' },
        { x: 3080, y: 1290, type: 'HEALTH' },
        { x: 920, y: 910, type: 'AMMO' },
        { x: 2680, y: 910, type: 'SHIELD' }
      ]
    },

    orbital_neon: {
      id: 'orbital_neon',
      name: 'Orbital — Zero-G Neon Deck',
      width: 3600,
      height: 1900,
      ambientType: 'orbital',
      platformStyle: 'cyber_deck',
      skyTop: '#020617',
      skyMid: '#0F172A',
      skyBottom: '#1E1B4B',
      hillFar: '#1E1B4B',
      hillNear: '#0F172A',
      horizonColor: '#00F5D4',
      platformFill: '#0F172A',
      steelFill: '#1E293B',
      steelBorder: 'rgba(0, 245, 212, 0.55)',
      topCapColor: '#00F5D4',
      accentColor: '#00F5D4',
      caveZones: [],
      platforms: perimeter(3600, 1900).concat([
        { x: 260, y: 1340, w: 540, h: 36, type: 'steel' },
        { x: 2800, y: 1340, w: 540, h: 36, type: 'steel' },
        { x: 1240, y: 1260, w: 1120, h: 36, type: 'steel' },
        { x: 640, y: 920, w: 540, h: 32, type: 'steel' },
        { x: 2420, y: 920, w: 540, h: 32, type: 'steel' },
        { x: 1460, y: 640, w: 680, h: 32, type: 'steel' },
        { x: 1020, y: 520, w: 280, h: 28, type: 'earth' },
        { x: 2300, y: 520, w: 280, h: 28, type: 'earth' }
      ]),
      props: [
        { type: 'crystal', x: 520, y: 1760, s: 1.1 },
        { type: 'crystal', x: 3080, y: 1760, s: 1.1 },
        { type: 'crystal', x: 1800, y: 1260, s: 1.0 },
        { type: 'radar', x: 1800, y: 640, s: 1.0 }
      ],
      spawns: [
        { x: 280, y: 1680 },
        { x: 3320, y: 1680 },
        { x: 880, y: 860 },
        { x: 2720, y: 860 },
        { x: 1800, y: 580 },
        { x: 1800, y: 1200 }
      ],
      pickups: [
        { x: 1800, y: 590, type: 'WEAPON_CRATE', weaponId: 'hvy_railgun' },
        { x: 1140, y: 470, type: 'SPEED' },
        { x: 2460, y: 470, type: 'DAMAGE' },
        { x: 520, y: 1290, type: 'SHIELD' },
        { x: 3080, y: 1290, type: 'HEALTH' },
        { x: 1800, y: 1210, type: 'AMMO' }
      ]
    }
  };

  function getAllMaps() {
    return Object.values(MAPS);
  }

  function getMap(id) {
    return MAPS[id] || MAPS.jungle_battlefield;
  }

  return {
    MAPS,
    getAllMaps,
    getMap
  };
})();
